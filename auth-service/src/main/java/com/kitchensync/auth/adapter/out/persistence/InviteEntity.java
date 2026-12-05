package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.InviteStatus;
import com.kitchensync.auth.domain.MemberRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-entity voor invites (spec §3.2): token = primary key, single-use. */
@Entity
@Table(name = "invites")
public class InviteEntity {

  @Id
  @Column(name = "token")
  private String token;

  @Column(name = "household_id", nullable = false)
  private UUID householdId;

  @Column(nullable = false)
  private String email;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private MemberRole role;

  @Column(name = "created_by", nullable = false)
  private UUID createdBy;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private InviteStatus status;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  protected InviteEntity() {}

  public InviteEntity(
      String token,
      UUID householdId,
      String email,
      MemberRole role,
      UUID createdBy,
      InviteStatus status,
      Instant expiresAt) {
    this.token = token;
    this.householdId = householdId;
    this.email = email;
    this.role = role;
    this.createdBy = createdBy;
    this.status = status;
    this.expiresAt = expiresAt;
  }

  public String getToken() {
    return token;
  }

  public UUID getHouseholdId() {
    return householdId;
  }

  public String getEmail() {
    return email;
  }

  public MemberRole getRole() {
    return role;
  }

  public UUID getCreatedBy() {
    return createdBy;
  }

  public InviteStatus getStatus() {
    return status;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public void setStatus(InviteStatus status) {
    this.status = status;
  }
}
