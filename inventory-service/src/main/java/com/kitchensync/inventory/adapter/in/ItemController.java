package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogApiException;
import com.kitchensync.inventory.application.CatalogDtos.CreateItemRequest;
import com.kitchensync.inventory.application.CatalogDtos.DiscardItemRequest;
import com.kitchensync.inventory.application.CatalogDtos.ItemResponse;
import com.kitchensync.inventory.application.CatalogDtos.UpdateItemRequest;
import com.kitchensync.inventory.application.ItemUseCases;
import com.kitchensync.inventory.domain.StorageLocation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Items-API (spec §4.3): GET list (filters: location, expiringWithin), POST (product- of handmatig
 * item), PATCH (quantity/location/expiry — gebruikersbeslissing 3e: expiry handmatig
 * overschrijfbaar), POST discard (→ afvalhistoriek).
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): de household-context komt uit de {@code X-Household-Id}-
 * header (de gateway heeft die gevalideerd tegen het token-claim); {@link GatewayClaimsFilter} vult
 * de SecurityContext uit de headers + secret.
 */
@RestController
@RequestMapping("/api/items")
public class ItemController {

  private final ItemUseCases useCases;

  public ItemController(ItemUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping
  public List<ItemResponse> list(
      @RequestParam(required = false) StorageLocation location,
      @RequestParam(required = false) Integer expiringWithin,
      HttpServletRequest request) {
    return useCases.list(householdId(request), location, expiringWithin);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ItemResponse create(@RequestBody CreateItemRequest body, HttpServletRequest request) {
    return useCases.create(householdId(request), body);
  }

  @PatchMapping("/{id}")
  public ItemResponse update(
      @PathVariable UUID id, @RequestBody UpdateItemRequest body, HttpServletRequest request) {
    return useCases.update(id, householdId(request), body);
  }

  @PostMapping("/{id}/discard")
  public ItemResponse discard(
      @PathVariable UUID id, @RequestBody DiscardItemRequest body, HttpServletRequest request) {
    return useCases.discard(id, householdId(request), body);
  }

  /** X-Household-Id-header → UUID (de gateway heeft de waarde al gevalideerd tegen het token). */
  static UUID householdId(HttpServletRequest request) {
    String header = request.getHeader(GatewayClaimsFilter.HOUSEHOLD_ID_HEADER);
    if (header == null || header.isBlank()) {
      throw new CatalogApiException(
          "X-Household-Id header ontbreekt (vereist voor /api-endpoints)",
          CatalogApiException.Code.HOUSEHOLD_REQUIRED,
          400);
    }
    try {
      return UUID.fromString(header.trim());
    } catch (IllegalArgumentException e) {
      throw new CatalogApiException(
          "X-Household-Id is geen geldige UUID", CatalogApiException.Code.HOUSEHOLD_INVALID, 400);
    }
  }
}
