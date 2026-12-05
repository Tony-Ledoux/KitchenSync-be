package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.Item;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Mongo-document voor {@code items} (spec §3.3). Tenant-isolatie: alle queries filteren op
 * householdId (ArchUnit-regel 4). expiryDate is {@code LocalDate} (dag-granulariteit).
 */
@Document("items")
@CompoundIndexes({
  @CompoundIndex(name = "idx_household_status", def = "{'householdId': 1, 'status': 1}"),
  @CompoundIndex(name = "idx_expiry", def = "{'expiryDate': 1}")
})
class ItemEntity {

  @Id private String id;

  private UUID householdId;
  private UUID productId;
  private String name;
  private BigDecimal quantity;
  private String unit;
  private String location;
  private LocalDate expiryDate;
  private Instant addedAt;
  private String status;

  ItemEntity() {}

  static ItemEntity fromDomain(Item item) {
    ItemEntity entity = new ItemEntity();
    entity.id = item.id().toString();
    entity.householdId = item.householdId();
    entity.productId = item.productId();
    entity.name = item.name();
    entity.quantity = item.quantity();
    entity.unit = item.unit();
    entity.location = item.location().name();
    entity.expiryDate = item.expiryDate();
    entity.addedAt = item.addedAt();
    entity.status = item.status().name();
    return entity;
  }

  Item toDomain() {
    return Item.restore(
        UUID.fromString(id),
        householdId,
        productId,
        name,
        quantity,
        unit,
        com.kitchensync.inventory.domain.StorageLocation.valueOf(location),
        expiryDate,
        addedAt,
        com.kitchensync.inventory.domain.ItemStatus.valueOf(status));
  }
}
