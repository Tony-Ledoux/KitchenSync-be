package com.kitchensync.shoppinglist.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA-entity voor {@code shopping_lists} (spec §3.6). UUID = uuid (PostgreSQL). */
@Entity
@Table(name = "shopping_lists")
public class ShoppingListEntity {

  @Id
  @Column(name = "id", nullable = false)
  private UUID id;

  @Column(name = "household_id", nullable = false)
  private UUID householdId;

  @Column(name = "week_start", nullable = false)
  private LocalDate weekStart;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 16)
  private com.kitchensync.shoppinglist.domain.ShoppingList.Status status;

  @Column(name = "generated_from_menu_id")
  private UUID generatedFromMenuId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected ShoppingListEntity() {}

  public ShoppingListEntity(
      UUID id,
      UUID householdId,
      LocalDate weekStart,
      com.kitchensync.shoppinglist.domain.ShoppingList.Status status,
      UUID generatedFromMenuId,
      Instant createdAt) {
    this.id = id;
    this.householdId = householdId;
    this.weekStart = weekStart;
    this.status = status;
    this.generatedFromMenuId = generatedFromMenuId;
    this.createdAt = createdAt;
  }

  public UUID getId() {
    return id;
  }

  public UUID getHouseholdId() {
    return householdId;
  }

  public LocalDate getWeekStart() {
    return weekStart;
  }

  public com.kitchensync.shoppinglist.domain.ShoppingList.Status getStatus() {
    return status;
  }

  public UUID getGeneratedFromMenuId() {
    return generatedFromMenuId;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
