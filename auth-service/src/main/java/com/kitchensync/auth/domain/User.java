package com.kitchensync.auth.domain;

import java.time.Instant;
import java.util.UUID;

/** Gebruikersaccount (Identity & Household). Zuiver domeinobject. */
public final class User {

  private final UUID id;
  private final String email;
  private final String passwordHash;
  private final String displayName;
  private final GlobalRole globalRole;
  private final Instant createdAt;

  public User(
      UUID id, String email, String passwordHash, String displayName, GlobalRole globalRole) {
    this.id = id;
    this.email = email;
    this.passwordHash = passwordHash;
    this.displayName = displayName;
    this.globalRole = globalRole;
    this.createdAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public String email() {
    return email;
  }

  public String passwordHash() {
    return passwordHash;
  }

  public String displayName() {
    return displayName;
  }

  public GlobalRole globalRole() {
    return globalRole;
  }

  public Instant createdAt() {
    return createdAt;
  }
}
