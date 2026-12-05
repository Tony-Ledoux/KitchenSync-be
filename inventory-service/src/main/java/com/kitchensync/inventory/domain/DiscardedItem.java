package com.kitchensync.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Historiek-record (UBL §2: "DiscardedItem"): wat, hoeveel, waarom en wanneer weggegooid. Dit is de
 * bron van GET /api/waste/summary en wordt nooit gecast (§5.4). Immutable value object.
 */
public record DiscardedItem(
    UUID id,
    UUID householdId,
    UUID productId,
    String name,
    BigDecimal quantity,
    String unit,
    DiscardReason reason,
    Instant discardedAt) {

  public DiscardedItem {
    if (id == null || householdId == null || name == null) {
      throw new IllegalArgumentException("id, householdId en name zijn verplicht");
    }
    if (reason == null) {
      throw new IllegalArgumentException("reason is verplicht");
    }
  }
}
