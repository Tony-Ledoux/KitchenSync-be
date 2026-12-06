package com.kitchensync.shoppinglist.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Poort naar inventory-service (fase 5, directe REST). Levert de voorraad-snapshot (EAN's +
 * voorraad-items) voor de generate-aftrek (spec §4.6) + productnamen voor menu-items; stub in
 * tests.
 */
public interface InventoryClient {

  /** Actieve voorraad-items van het huishouden. */
  List<StockItem> stock(UUID householdId);

  /** EAN → productnaam (genormaliseerd); ontbrekende EAN's worden weggelaten. */
  Map<String, String> productNames(List<String> eans, UUID householdId);

  /** Read-model: één voorraad-item. */
  record StockItem(UUID id, String ean13, String name, java.time.LocalDate expiresAt) {}
}
