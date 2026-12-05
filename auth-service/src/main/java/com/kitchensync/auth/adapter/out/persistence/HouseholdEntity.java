package com.kitchensync.auth.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-entity voor households (tenant). */
@Entity
@Table(name = "households")
public class HouseholdEntity {

  @Id private UUID id;

  @Column(nullable = false)
  private String name;

  @Column(name = "created_by_user_id", nullable = false)
  private UUID createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected HouseholdEntity() {}

  public HouseholdEntity(UUID id, String name, UUID createdByUserId) {
    this.id = id;
    this.name = name;
    this.createdByUserId = createdByUserId;
    this.createdAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public UUID getCreatedByUserId() {
    return createdByUserId;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
