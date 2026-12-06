package com.kitchensync.shoppinglist.adapter.in;

import com.kitchensync.shoppinglist.application.ShoppingListDtos.AddItemRequest;
import com.kitchensync.shoppinglist.application.ShoppingListDtos.ShoppingListResponse;
import com.kitchensync.shoppinglist.application.ShoppingListDtos.UpdateItemRequest;
import com.kitchensync.shoppinglist.application.ShoppingListUseCases;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Shopping-list-API (fase 5, spec §4.6): generate uit het actieve menu (V13), handmatig item,
 * afvinken/verwijderen (SSE-broadcast, V14), lijst-weergave + SSE-stream. Authenticatie via
 * gateway-headers (fase 5 JWT-trust): household-context uit {@code X-Household-Id} (fail-closed
 * housekeeping: 400 bij ontbreekt/kapot).
 */
@RestController
@RequestMapping("/api/shopping-lists")
public class ShoppingListController {

  private final ShoppingListUseCases useCases;
  private final SseListEventPublisher ssePublisher;

  public ShoppingListController(ShoppingListUseCases useCases, SseListEventPublisher ssePublisher) {
    this.useCases = useCases;
    this.ssePublisher = ssePublisher;
  }

  /** Genereer (of hergebruik) de lijst van deze week; {@code weekStart} optioneel (V13). */
  @PostMapping("/generate")
  @ResponseStatus(HttpStatus.CREATED)
  public ShoppingListResponse generate(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate weekStart,
      @RequestParam(required = false) java.util.List<UUID> mustUseItems,
      HttpServletRequest servletRequest) {
    return useCases.generate(householdId(servletRequest), weekStart, mustUseItems);
  }

  /** Lijst + items (met source-flag). */
  @GetMapping("/{listId}")
  public ShoppingListResponse get(@PathVariable UUID listId, HttpServletRequest servletRequest) {
    return useCases.get(householdId(servletRequest), listId);
  }

  /** Handmatig item toevoegen (SSE ITEM_ADDED). */
  @PostMapping("/{listId}/items")
  @ResponseStatus(HttpStatus.CREATED)
  public ShoppingListResponse addItem(
      @PathVariable UUID listId,
      @RequestBody AddItemRequest request,
      HttpServletRequest servletRequest) {
    return useCases.addItem(householdId(servletRequest), listId, request);
  }

  /** Afvinken wijzigen (SSE ITEM_UPDATED + eventueel LIST_COMPLETED). */
  @PatchMapping("/{listId}/items/{itemId}")
  public ShoppingListResponse updateItem(
      @PathVariable UUID listId,
      @PathVariable UUID itemId,
      @RequestBody UpdateItemRequest request,
      HttpServletRequest servletRequest) {
    return useCases.updateItem(householdId(servletRequest), listId, itemId, request.checkedOff());
  }

  /** Item verwijderen (SSE ITEM_REMOVED). */
  @DeleteMapping("/{listId}/items/{itemId}")
  public ShoppingListResponse removeItem(
      @PathVariable UUID listId, @PathVariable UUID itemId, HttpServletRequest servletRequest) {
    return useCases.removeItem(householdId(servletRequest), listId, itemId);
  }

  /**
   * SSE-stream (spec §4.6): {@code LIST_ITEM_ADDED/UPDATED/REMOVED} + {@code LIST_COMPLETED}.
   * Gateway: SSE-passthrough (geen buffering).
   */
  @GetMapping("/{listId}/stream")
  public SseEmitter stream(@PathVariable UUID listId, HttpServletRequest servletRequest) {
    // Tenant-check vóór de stream: alleen de eigenaar-lijst streamen (404 anders).
    useCases.get(householdId(servletRequest), listId);
    return ssePublisher.register(listId);
  }

  // --- Helper (patroon recipe/menu; JWT-trust: claims uit headers) ---

  static UUID householdId(HttpServletRequest request) {
    String header = request.getHeader(GatewayClaimsFilter.HOUSEHOLD_ID_HEADER);
    if (header == null || header.isBlank()) {
      throw new com.kitchensync.shoppinglist.application.ShoppingListApiException(
          "X-Household-Id header ontbreekt (vereist voor /api-endpoints)",
          com.kitchensync.shoppinglist.application.ShoppingListApiException.Code.BAD_REQUEST,
          400);
    }
    try {
      return UUID.fromString(header);
    } catch (IllegalArgumentException e) {
      throw new com.kitchensync.shoppinglist.application.ShoppingListApiException(
          "X-Household-Id is geen geldige UUID",
          com.kitchensync.shoppinglist.application.ShoppingListApiException.Code.BAD_REQUEST,
          400);
    }
  }
}
