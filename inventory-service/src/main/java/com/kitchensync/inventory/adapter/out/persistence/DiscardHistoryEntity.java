package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.DiscardedItem;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Mongo-document voor {@code discard_history} (spec §3.3). Historiek-record met reden — bron van
 * GET /api/waste/summary; nooit gecast (§5.4).
 */
@Document("discard_history")
@CompoundIndexes({
  @CompoundIndex(name = "idx_household_discarded", def = "{'householdId': 1, 'discardedAt': -1}")
})
class DiscardHistoryEntity {

  @Id private String id;

  private UUID householdId;
  private UUID productId;
  private String name;
  private BigDecimal quantity;
  private String unit;
  private String reason;
  private Instant discardedAt;

  DiscardHistoryEntity() {}

  static DiscardHistoryEntity fromDomain(DiscardedItem record) {
    DiscardHistoryEntity entity = new DiscardHistoryEntity();
    entity.id = record.id().toString();
    entity.householdId = record.householdId();
    entity.productId = record.productId();
    entity.name = record.name();
    entity.quantity = record.quantity();
    entity.unit = record.unit();
    entity.reason = record.reason().name();
    entity.discardedAt = record.discardedAt();
    return entity;
  }

  DiscardedItem toDomain() {
    return new DiscardedItem(
        UUID.fromString(id),
        householdId,
        productId,
        name,
        quantity,
        unit,
        com.kitchensync.inventory.domain.DiscardReason.valueOf(reason),
        discardedAt);
  }
}
