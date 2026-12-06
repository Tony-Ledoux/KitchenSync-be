package com.kitchensync.shoppinglist.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** JPA-entity voor {@code list_items} (spec §3.6). FK naar shopping_lists (ON DELETE CASCADE). */
@Entity
@Table(name = "list_items")
public class ListItemEntity {

  @Id
  @Column(name = "id", nullable = false)
  private UUID id;

  @Column(name = "list_id", nullable = false)
  private UUID listId;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "quantity", nullable = false, precision = 10, scale = 3)
  private BigDecimal quantity;

  @Column(name = "unit", length = 32)
  private String unit;

  @Enumerated(EnumType.STRING)
  @Column(name = "source", nullable = false, length = 16)
  private com.kitchensync.shoppinglist.domain.ShoppingList.Source source;

  @Column(name = "product_ean13", length = 13)
  private String productEan13;

  @Column(name = "checked_off", nullable = false)
  private boolean checkedOff;

  @Column(name = "checked_by")
  private UUID checkedBy;

  @Column(name = "checked_at")
  private Instant checkedAt;

  protected ListItemEntity() {}

  public ListItemEntity(
      UUID id,
      UUID listId,
      String name,
      BigDecimal quantity,
      String unit,
      com.kitchensync.shoppinglist.domain.ShoppingList.Source source,
      String productEan13,
      boolean checkedOff,
      UUID checkedBy,
      Instant checkedAt) {
    this.id = id;
    this.listId = listId;
    this.name = name;
    this.quantity = quantity;
    this.unit = unit;
    this.source = source;
    this.productEan13 = productEan13;
    this.checkedOff = checkedOff;
    this.checkedBy = checkedBy;
    this.checkedAt = checkedAt;
  }

  public UUID getId() {
    return id;
  }

  public UUID getListId() {
    return listId;
  }

  public String getName() {
    return name;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public String getUnit() {
    return unit;
  }

  public com.kitchensync.shoppinglist.domain.ShoppingList.Source getSource() {
    return source;
  }

  public String getProductEan13() {
    return productEan13;
  }

  public boolean isCheckedOff() {
    return checkedOff;
  }

  public UUID getCheckedBy() {
    return checkedBy;
  }

  public Instant getCheckedAt() {
    return checkedAt;
  }
}
