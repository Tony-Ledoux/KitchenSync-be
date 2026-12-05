package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;

/** Geneste bewaarregel in {@code products} (spec §3.3: storageRules per location). */
class StorageRuleDocument {

  private String location;
  private int shelfLifeDays;

  StorageRuleDocument() {}

  static StorageRuleDocument fromDomain(StorageRule rule) {
    StorageRuleDocument doc = new StorageRuleDocument();
    doc.location = rule.location().name();
    doc.shelfLifeDays = rule.shelfLifeDays();
    return doc;
  }

  StorageRule toDomain() {
    return new StorageRule(StorageLocation.valueOf(location), shelfLifeDays);
  }
}
