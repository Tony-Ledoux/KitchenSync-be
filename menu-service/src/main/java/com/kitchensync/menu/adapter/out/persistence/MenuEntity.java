package com.kitchensync.menu.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA-entity voor {@code menus} (spec §3.5). UUID = BINARY(16) (Hibernate-mapping). */
@Entity
@Table(name = "menus")
public class MenuEntity {

  @Id
  @Column(name = "id", nullable = false)
  private UUID id;

  @Column(name = "household_id", nullable = false)
  private UUID householdId;

  @Column(name = "week_start", nullable = false)
  private LocalDate weekStart;

  @Enumerated(EnumType.STRING)
  @Column(name = "engine", nullable = false, length = 16)
  private com.kitchensync.menu.domain.Menu.Engine engine;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected MenuEntity() {}

  public MenuEntity(
      UUID id,
      UUID householdId,
      LocalDate weekStart,
      com.kitchensync.menu.domain.Menu.Engine engine,
      Instant createdAt) {
    this.id = id;
    this.householdId = householdId;
    this.weekStart = weekStart;
    this.engine = engine;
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

  public com.kitchensync.menu.domain.Menu.Engine getEngine() {
    return engine;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
