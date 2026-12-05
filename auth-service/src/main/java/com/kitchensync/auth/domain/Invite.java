package com.kitchensync.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Uitnodiging voor een huishouden (spec §3.2): single-use, TTL 7 dagen. Immutable — elke
 * statusovergang geeft een nieuw object, zodat een verouderde referentie nooit een geldige overgang
 * kan "herhalen".
 */
public final class Invite {

  /** TTL conform spec §3.2 (invite-link + QR, Mailpit in dev). */
  public static final Duration TTL = Duration.ofDays(7);

  private final String token;
  private final UUID householdId;
  private final String email;
  private final MemberRole role;
  private final UUID createdBy;
  private final InviteStatus status;
  private final Instant expiresAt;

  private Invite(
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

  /** Nieuwe uitnodiging: PENDING, geldig gedurende {@link #TTL}. */
  public static Invite issue(
      String token, UUID householdId, String email, MemberRole role, UUID createdBy) {
    return new Invite(
        token, householdId, email, role, createdBy, InviteStatus.PENDING, Instant.now().plus(TTL));
  }

  /** Herconstitueert een bestaande uitnodiging (uit persistentie). */
  public static Invite restore(
      String token,
      UUID householdId,
      String email,
      MemberRole role,
      UUID createdBy,
      InviteStatus status,
      Instant expiresAt) {
    return new Invite(token, householdId, email, role, createdBy, status, expiresAt);
  }

  /** Geldig = PENDING én niet verlopen. */
  public boolean isUsableAt(Instant moment) {
    return status == InviteStatus.PENDING && moment.isBefore(expiresAt);
  }

  /** Intrekken (DELETE /invites/{token}). */
  public Invite revoke() {
    requirePending();
    return copyWithStatus(InviteStatus.REVOKED);
  }

  /** Accepteren (POST /invites/accept). */
  public Invite accept() {
    requirePending();
    return copyWithStatus(InviteStatus.ACCEPTED);
  }

  private void requirePending() {
    if (status != InviteStatus.PENDING) {
      throw new IllegalStateException("Invite is niet meer open: " + status);
    }
  }

  private Invite copyWithStatus(InviteStatus newStatus) {
    return new Invite(token, householdId, email, role, createdBy, newStatus, expiresAt);
  }

  public String token() {
    return token;
  }

  public UUID householdId() {
    return householdId;
  }

  public String email() {
    return email;
  }

  public MemberRole role() {
    return role;
  }

  public UUID createdBy() {
    return createdBy;
  }

  public InviteStatus status() {
    return status;
  }

  public Instant expiresAt() {
    return expiresAt;
  }
}
