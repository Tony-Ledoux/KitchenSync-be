package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.MemberRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-entity voor user_households (lidmaatschap met rol). */
@Entity
@Table(name = "user_households")
public class MembershipEntity {

  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "household_id", nullable = false)
  private UUID householdId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private MemberRole role;

  @Column(name = "joined_at", nullable = false)
  private Instant joinedAt;

  protected MembershipEntity() {}

  public MembershipEntity(UUID id, UUID userId, UUID householdId, MemberRole role) {
    this.id = id;
    this.userId = userId;
    this.householdId = householdId;
    this.role = role;
    this.joinedAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getHouseholdId() {
    return householdId;
  }

  public MemberRole getRole() {
    return role;
  }

  public Instant getJoinedAt() {
    return joinedAt;
  }
}
