package com.kitchensync.auth.domain;

import java.time.Instant;
import java.util.UUID;

/** Huishouden = tenant. Alle domein-data draagt householdId. */
public final class Household {

  private final UUID id;
  private final String name;
  private final UUID createdByUserId;
  private final Instant createdAt;

  public Household(UUID id, String name, UUID createdByUserId) {
    this.id = id;
    this.name = name;
    this.createdByUserId = createdByUserId;
    this.createdAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public String name() {
    return name;
  }

  public UUID createdByUserId() {
    return createdByUserId;
  }

  public Instant createdAt() {
    return createdAt;
  }
}
