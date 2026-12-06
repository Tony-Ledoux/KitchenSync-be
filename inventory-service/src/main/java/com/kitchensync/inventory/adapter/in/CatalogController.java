package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogApiException;
import com.kitchensync.inventory.application.CatalogDtos.CreateHouseholdProductRequest;
import com.kitchensync.inventory.application.CatalogDtos.ProductPage;
import com.kitchensync.inventory.application.CatalogDtos.ProductResponse;
import com.kitchensync.inventory.application.CatalogUseCases;
import com.kitchensync.inventory.domain.Scope;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalogus-API (spec §4.3): GET list/detail, POST HOUSEHOLD, submit-for-review, fork.
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): de household-context komt uit de {@code X-Household-Id}-
 * header (de gateway heeft die gevalideerd tegen het token-claim); {@link GatewayClaimsFilter} vult
 * de SecurityContext uit de headers + secret.
 */
@RestController
@RequestMapping("/api/catalog/products")
public class CatalogController {

  private final CatalogUseCases useCases;

  public CatalogController(CatalogUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping
  public ProductPage list(
      @RequestParam(required = false) String search,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) Scope scope,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      HttpServletRequest request) {
    return useCases.listEffective(householdId(request), search, category, scope, page, size);
  }

  @GetMapping("/{ean13}")
  public ProductResponse getByEan13(@PathVariable String ean13, HttpServletRequest request) {
    return useCases.getByEan13(ean13, householdId(request));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ProductResponse create(
      @RequestBody CreateHouseholdProductRequest body, HttpServletRequest request) {
    return useCases.createHousehold(householdId(request), body);
  }

  @PostMapping("/{id}/submit-for-review")
  public ProductResponse submitForReview(@PathVariable UUID id, HttpServletRequest request) {
    return useCases.submitForReview(id, householdId(request), userId(request));
  }

  @PostMapping("/{id}/fork")
  @ResponseStatus(HttpStatus.CREATED)
  public ProductResponse fork(@PathVariable UUID id, HttpServletRequest request) {
    return useCases.fork(id, householdId(request));
  }

  // --- Helpers (JWT-trust: household uit de gateway-header, user uit de authenticatie) ---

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

  /** User-id uit de SecurityContext (GatewayClaimsFilter zet de UUID als principal). */
  static UUID userId(HttpServletRequest request) {
    Object principal =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication()
            .getPrincipal();
    if (principal instanceof UUID uuid) {
      return uuid;
    }
    throw new CatalogApiException(
        "Geen geldige user-context", CatalogApiException.Code.FORBIDDEN, 403);
  }
}
