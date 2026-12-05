package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.GlobalRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-entity voor users (Identity & Household-context). */
@Entity
@Table(name = "users")
public class UserEntity {

  @Id private UUID id;

  @Column(nullable = false, unique = true)
  private String email;

  @Column(name = "password_hash", nullable = false)
  private String passwordHash;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Enumerated(EnumType.STRING)
  @Column(name = "global_role", nullable = false)
  private GlobalRole globalRole;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected UserEntity() {}

  public UserEntity(
      UUID id, String email, String passwordHash, String displayName, GlobalRole globalRole) {
    this.id = id;
    this.email = email;
    this.passwordHash = passwordHash;
    this.displayName = displayName;
    this.globalRole = globalRole;
    this.createdAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getEmail() {
    return email;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public String getDisplayName() {
    return displayName;
  }

  public GlobalRole getGlobalRole() {
    return globalRole;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setGlobalRole(GlobalRole globalRole) {
    this.globalRole = globalRole;
  }
}
