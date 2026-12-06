package com.kitchensync.menu.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Poort naar inventory-service (patroon InventoryClient recipe 4f). Levert de voorraad-snapshot (
 * EAN's + voorraad-items met vervaldata) voor de menu-scoring: +30 per ingredient in voorraad, +40
 * per item dat binnen 5 dagen vervalt (spec §5.2 "verbruik-eerst").
 */
public interface InventoryClient {

  /** Actieve voorraad-items van het huishouden. */
  List<StockItem> stock(UUID householdId);

  /** EAN → allergeen-strings (genormaliseerd lowercase); ontbrekende EAN's worden weggelaten. */
  Map<String, List<String>> allergensForEans(List<String> eans, UUID householdId);

  /** Read-model: één voorraad-item met vervaldatum (null = geen houdbaarheid). */
  record StockItem(UUID id, String ean13, String name, java.time.LocalDate expiresAt) {}
}
