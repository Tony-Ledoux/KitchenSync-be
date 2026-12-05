package com.kitchensync.inventory.domain;

/**
 * Bewaarregel: houdbaarheid (in dagen) van een product op één opslaglocatie (spec §3.3:
 * storageRules per location). Vlees-voorbeeld: koelkast 3 d ↔ vriezer 180 d.
 */
public record StorageRule(StorageLocation location, int shelfLifeDays) {

  public StorageRule {
    if (location == null) {
      throw new IllegalArgumentException("StorageLocation is verplicht");
    }
    if (shelfLifeDays < 0) {
      throw new IllegalArgumentException("shelfLifeDays mag niet negatief zijn");
    }
  }
}
