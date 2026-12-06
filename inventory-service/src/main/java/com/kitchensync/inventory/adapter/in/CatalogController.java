package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogApiException;
import com.kitchensync.inventory.application.CatalogDtos.CreateHouseholdProductRequest;
import com.kitchensync.inventory.application.CatalogDtos.ProductPage;
import com.kitchensync.inventory.application.CatalogDtos.ProductResponse;
import com.kitchensync.inventory.application.CatalogUseCases;
import com.kitchensync.inventory.domain.Scope;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalogus-API (spec §4.3): GET list/detail, POST HOUSEHOLD, submit-for-review, fork. De
 * household-context komt uit de gevalideerde token-claims (hh) — de filter {@link
 * HouseholdContextFilter} heeft X-Household-Id ↔ hh al gevalideerd slice 3c.
 *
 * <p>NB: {@code @AuthenticationPrincipal} levert de <em>principal</em> (het {@link Jwt}-object),
 * niet de {@code JwtAuthenticationToken} — een eerdere poging met token-type gaf stil null.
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
      @AuthenticationPrincipal Jwt jwt) {
    return useCases.listEffective(householdId(jwt), search, category, scope, page, size);
  }

  @GetMapping("/{ean13}")
  public ProductResponse getByEan13(@PathVariable String ean13, @AuthenticationPrincipal Jwt jwt) {
    return useCases.getByEan13(ean13, householdId(jwt));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ProductResponse create(
      @RequestBody CreateHouseholdProductRequest request, @AuthenticationPrincipal Jwt jwt) {
    return useCases.createHousehold(householdId(jwt), request);
  }

  @PostMapping("/{id}/submit-for-review")
  public ProductResponse submitForReview(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
    return useCases.submitForReview(id, householdId(jwt), userId(jwt));
  }

  @PostMapping("/{id}/fork")
  @ResponseStatus(HttpStatus.CREATED)
  public ProductResponse fork(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
    return useCases.fork(id, householdId(jwt));
  }

  // --- Helpers ---

  static UUID householdId(Jwt jwt) {
    String hh = jwt.getClaimAsString("hh");
    if (hh == null || hh.isBlank()) {
      throw new CatalogApiException(
          "Token heeft geen huishouden-claim", CatalogApiException.Code.FORBIDDEN, 403);
    }
    return UUID.fromString(hh);
  }

  static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
