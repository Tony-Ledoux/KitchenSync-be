package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogDtos.CreateItemRequest;
import com.kitchensync.inventory.application.CatalogDtos.DiscardItemRequest;
import com.kitchensync.inventory.application.CatalogDtos.ItemResponse;
import com.kitchensync.inventory.application.CatalogDtos.UpdateItemRequest;
import com.kitchensync.inventory.application.ItemUseCases;
import com.kitchensync.inventory.domain.StorageLocation;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
 * item), PATCH (quantity/location/expiry — usersbeslissing 3e: expiry handmatig overschrijfbaar),
 * POST discard (→ afvalhistoriek). Household-context uit de gevalideerde token-claims (hh),
 * X-Household-Id ↔ hh al gevalideerd door {@link HouseholdContextFilter}.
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
      @AuthenticationPrincipal Jwt jwt) {
    return useCases.list(CatalogController.householdId(jwt), location, expiringWithin);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ItemResponse create(
      @RequestBody CreateItemRequest request, @AuthenticationPrincipal Jwt jwt) {
    return useCases.create(CatalogController.householdId(jwt), request);
  }

  @PatchMapping("/{id}")
  public ItemResponse update(
      @PathVariable UUID id,
      @RequestBody UpdateItemRequest request,
      @AuthenticationPrincipal Jwt jwt) {
    return useCases.update(id, CatalogController.householdId(jwt), request);
  }

  @PostMapping("/{id}/discard")
  public ItemResponse discard(
      @PathVariable UUID id,
      @RequestBody DiscardItemRequest request,
      @AuthenticationPrincipal Jwt jwt) {
    return useCases.discard(id, CatalogController.householdId(jwt), request);
  }
}
