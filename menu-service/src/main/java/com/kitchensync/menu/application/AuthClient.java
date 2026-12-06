package com.kitchensync.menu.application;

import java.util.List;
import java.util.UUID;

/**
 * Poort naar auth-service (patroon InventoryClient recipe 4f: application-laag definieert,
 * adapter.out implementeert; stub in tests). Levert de dieetprofielen (allergenen/preferenties/
 * dislikes van leden + dependents) voor de menu-engine (spec §4.7, V16) — menu "kent" dieet-
 * profielen niet zelf.
 */
public interface AuthClient {

  /** Alle dieetprofielen van het huishouden (leden + dependents). */
  List<DietProfile> dietProfiles(UUID householdId);

  /** Read-model: één profiel (lid of dependent) met dieet-sets. */
  record DietProfile(
      String kind,
      UUID id,
      String displayName,
      List<String> allergens,
      List<String> preferences,
      List<String> dislikes) {}
}
