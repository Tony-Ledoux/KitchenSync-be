package com.kitchensync.auth.domain;

import java.time.Instant;
import java.util.UUID;

/** Lidmaatschap van een user in een huishouden, met rol. */
public final class Membership {

  private final UUID id;
  private final UUID userId;
  private final UUID householdId;
  private final MemberRole role;
  private final Instant joinedAt;

  public Membership(UUID id, UUID userId, UUID householdId, MemberRole role) {
    this.id = id;
    this.userId = userId;
    this.householdId = householdId;
    this.role = role;
    this.joinedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID userId() {
    return userId;
  }

  public UUID householdId() {
    return householdId;
  }

  public MemberRole role() {
    return role;
  }

  public Instant joinedAt() {
    return joinedAt;
  }
}
