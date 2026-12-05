package com.kitchensync.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Refresh-token (spec §4.1.1 token-tweeluik): géén JWT maar een cryptografisch random token, bound
 * aan {@code userId + householdId} (tenant-bewaking). In de DB staat uitsluitend de SHA-256-hash —
 * een gelekte database levert geen bruikbare tokens op.
 *
 * <p>Immutable: rotatie en revocation geven nieuwe objecten, zodat een verouderde referentie geen
 * overgang kan "herhalen".
 */
public final class RefreshToken {

  /** TTL conform spec §4.1.1 (refresh 30 dagen). */
  public static final Duration TTL = Duration.ofDays(30);

  private final UUID id;
  private final UUID userId;
  private final UUID householdId;
  private final String tokenHash;
  private final Instant expiresAt;
  private final Instant createdAt;
  private final Instant revokedAt;

  private RefreshToken(
      UUID id,
      UUID userId,
      UUID householdId,
      String tokenHash,
      Instant expiresAt,
      Instant createdAt,
      Instant revokedAt) {
    this.id = id;
    this.userId = userId;
    this.householdId = householdId;
    this.tokenHash = tokenHash;
    this.expiresAt = expiresAt;
    this.createdAt = createdAt;
    this.revokedAt = revokedAt;
  }

  /**
   * Nieuw token, geldig gedurende {@link #TTL} vanaf {@code now}. {@code tokenHash} is al gehasht
   * (de plaintext-token verlaat de application-laag nooit als zodanig terug naar de DB).
   */
  public static RefreshToken issue(
      UUID id, UUID userId, UUID householdId, String tokenHash, Instant now) {
    return new RefreshToken(id, userId, householdId, tokenHash, now.plus(TTL), now, null);
  }

  /** Herconstitueert een bestaand token (uit persistentie). */
  public static RefreshToken restore(
      UUID id,
      UUID userId,
      UUID householdId,
      String tokenHash,
      Instant expiresAt,
      Instant createdAt,
      Instant revokedAt) {
    return new RefreshToken(id, userId, householdId, tokenHash, expiresAt, createdAt, revokedAt);
  }

  /** Geldig = niet ge revoked én niet verlopen. */
  public boolean isUsableAt(Instant moment) {
    return revokedAt == null && moment.isBefore(expiresAt);
  }

  /** Revocation (logout, lid-verwijdering, rolwijziging — spec §4.1.1). */
  public RefreshToken revoke(Instant now) {
    if (revokedAt != null) {
      return this;
    }
    return new RefreshToken(id, userId, householdId, tokenHash, expiresAt, createdAt, now);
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

  public String tokenHash() {
    return tokenHash;
  }

  public Instant expiresAt() {
    return expiresAt;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant revokedAt() {
    return revokedAt;
  }
}
