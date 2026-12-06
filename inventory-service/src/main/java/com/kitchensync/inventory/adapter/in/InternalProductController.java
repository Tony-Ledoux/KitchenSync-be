package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogDtos.ProductAllergens;
import com.kitchensync.inventory.application.CatalogUseCases;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interne API (spec §4.7 + default V2, docs/open-questions-fase4-5.md): {@code GET
 * /internal/products/allergens?eans=…&householdId=…} — allergeen-lookup voor de recepten-API
 * (recipe-service roept dit aan met X-Internal-Secret).
 *
 * <p>Geen JWT hier: de guard is {@link InternalSecretFilter} (X-Internal-Secret). householdId is
 * een query-param (service-to-service, geen user-context) — de lookup filtert op de EFFECTIEVE
 * catalogus van dat huishouden (tenant-isolatie).
 */
@RestController
@RequestMapping("/internal/products")
public class InternalProductController {

  private final CatalogUseCases useCases;

  public InternalProductController(CatalogUseCases useCases) {
    this.useCases = useCases;
  }

  /** Allergenen per opgegeven EAN; ontbrekende EAN's worden weggelaten. */
  @GetMapping("/allergens")
  public List<ProductAllergens> allergens(
      @RequestParam List<String> eans, @RequestParam UUID householdId) {
    return useCases.allergensForEans(eans, householdId);
  }
}
