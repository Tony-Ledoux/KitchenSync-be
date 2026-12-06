package com.kitchensync.recipe.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Poort naar inventory-service (patroon LlmClient: application-laag definieert, adapter.out
 * implementeert; stub in tests). Levert de voorraad + product-allergenen voor de available-scoring
 * (slice 4f, spec §4.4) — recipe "kent" de voorraad niet zelf.
 */
public interface InventoryClient {

  /** EAN's van producten die dit huishouden in voorraad heeft (actieve items). */
  List<String> stockedEans(UUID householdId);

  /** EAN → allergeen-strings (genormaliseerd lowercase); ontbrekende EAN's worden weggelaten. */
  Map<String, List<String>> allergensForEans(List<String> eans, UUID householdId);
}
