package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogDtos.ItemResponse;
import com.kitchensync.inventory.application.ItemUseCases;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interne API (spec §4.7): {@code GET /internal/items?householdId=…} — voorraad voor de
 * shopping-list-berekening (shopping-list-service roept dit aan met X-Internal-Secret).
 *
 * <p>Geen JWT hier: de guard is {@link InternalSecretFilter} (X-Internal-Secret), geregistreerd
 * vóór de security-chain. householdId is een query-param (service-to-service, geen user-context).
 */
@RestController
@RequestMapping("/internal")
public class InternalItemController {

  private final ItemUseCases useCases;

  public InternalItemController(ItemUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping("/items")
  public List<ItemResponse> items(@RequestParam UUID householdId) {
    return useCases.list(householdId, null, null);
  }
}
