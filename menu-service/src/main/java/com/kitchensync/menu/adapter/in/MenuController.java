package com.kitchensync.menu.adapter.in;

import com.kitchensync.menu.application.GenerateMenuRequest;
import com.kitchensync.menu.application.MenuDtos.GeneratedMenu;
import com.kitchensync.menu.application.MenuUseCases;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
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

/**
 * Menu-API (fase 5, spec §4.5): POST generate, GET next-week, PATCH/DELETE item. Authenticatie via
 * gateway-headers (fase 5 JWT-trust): de household-context komt uit {@code X-Household-Id} — een
 * gevalideerd feit van de gateway (fail-closed housekeeping: 400 bij ontbreekt/kapot, §8-patroon
 * inventory/recipe).
 */
@RestController
@RequestMapping("/api/menus")
public class MenuController {

  private final MenuUseCases useCases;

  public MenuController(MenuUseCases useCases) {
    this.useCases = useCases;
  }

  /** Genereer het weekmenu (engine auto|rules|llm; §5.1 auto → LLM met rules-fallback). */
  @PostMapping("/generate")
  @ResponseStatus(HttpStatus.CREATED)
  public GeneratedMenu generate(
      @RequestBody GenerateMenuRequest request, HttpServletRequest servletRequest) {
    return useCases.generate(householdId(servletRequest), request);
  }

  /** Actief weekmenu (komende/actuele week) met receptdetails. */
  @GetMapping("/next-week")
  public GeneratedMenu nextWeek(HttpServletRequest servletRequest) {
    return useCases.nextWeek(householdId(servletRequest));
  }

  /** Dag/porties van één item wijzigen. */
  @PatchMapping("/{menuId}/items/{itemId}")
  public GeneratedMenu updateItem(
      @PathVariable UUID menuId,
      @PathVariable UUID itemId,
      @RequestParam(required = false) Integer dayOfWeek,
      @RequestParam(required = false) Integer servings,
      HttpServletRequest servletRequest) {
    return useCases.updateItem(householdId(servletRequest), menuId, itemId, dayOfWeek, servings);
  }

  /** Item uit het menu verwijderen. */
  @DeleteMapping("/{menuId}/items/{itemId}")
  public GeneratedMenu removeItem(
      @PathVariable UUID menuId, @PathVariable UUID itemId, HttpServletRequest servletRequest) {
    return useCases.removeItem(householdId(servletRequest), menuId, itemId);
  }

  // --- Helper (patroon recipe RecipeController; JWT-trust: claims uit headers) ---

  static UUID householdId(HttpServletRequest request) {
    String header = request.getHeader(GatewayClaimsFilter.HOUSEHOLD_ID_HEADER);
    if (header == null || header.isBlank()) {
      throw new com.kitchensync.menu.application.MenuApiException(
          "X-Household-Id header ontbreekt (vereist voor /api-endpoints)",
          com.kitchensync.menu.application.MenuApiException.Code.BAD_REQUEST,
          400);
    }
    try {
      return UUID.fromString(header);
    } catch (IllegalArgumentException e) {
      throw new com.kitchensync.menu.application.MenuApiException(
          "X-Household-Id is geen geldige UUID",
          com.kitchensync.menu.application.MenuApiException.Code.BAD_REQUEST,
          400);
    }
  }
}
