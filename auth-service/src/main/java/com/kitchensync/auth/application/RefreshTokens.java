package com.kitchensync.auth.application;

import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.RefreshToken;
import com.kitchensync.auth.domain.RefreshTokenRepository;
import com.kitchensync.auth.domain.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Issuer/verwerker van refresh-tokens (spec §4.1.1): 256 bit cryptografisch random, base64url; in
 * de DB staat uitsluitend de SHA-256-hash. Single-use met rotatie: {@link #rotate} revoket de
 * gebruikte token en geeft een nieuwe set terug. Tenant-bewaking: een token is bound aan {@code
 * user + household} en wordt alleen geroteerd als het lid nog bestaat.
 */
@Service
public class RefreshTokens {

  private static final int TOKEN_BYTES = 32; // 256 bit

  private final RefreshTokenRepository tokens;
  private final SecureRandom random = new SecureRandom();

  public RefreshTokens(RefreshTokenRepository tokens) {
    this.tokens = tokens;
  }

  /** Geldig nieuw token voor user + huishouden; geeft de plaintext één keer terug. */
  public Issued issue(User user, Membership membership, Instant now) {
    String plaintext = newToken();
    tokens.save(
        RefreshToken.issue(
            UUID.randomUUID(), user.id(), membership.householdId(), sha256(plaintext), now));
    return new Issued(plaintext, now.plus(RefreshToken.TTL));
  }

  /**
   * Rotatie (POST /auth/refresh): de gebruikte token ophalen op hash en verifiëren dat hij nog
   * bruikbaar is, revoken en de bound user/household teruggeven zodat de use-case het lidmaatschap
   * kan nalopen (tenant-bewaking). Geldt de token niet meer (verlopen, ge revoked, onbekend) →
   * null.
   */
  public Rotation rotate(String plaintext, Instant now) {
    RefreshToken stored = tokens.findByTokenHash(sha256(plaintext)).orElse(null);
    if (stored == null || !stored.isUsableAt(now)) {
      return null;
    }
    tokens.save(stored.revoke(now));
    sweep(now);
    return new Rotation(stored.userId(), stored.householdId());
  }

  /**
   * Logout (POST /auth/logout): revoket alle actieve refresh-tokens van user + huishouden van het
   * meegegeven token (een device-logout mag niet half hangen). Onbekend token → false.
   */
  public boolean logout(String plaintext, Instant now) {
    RefreshToken stored = tokens.findByTokenHash(sha256(plaintext)).orElse(null);
    if (stored == null) {
      return false;
    }
    revokeAll(stored.userId(), stored.householdId(), now);
    return true;
  }

  /** Lazy opschonen verlopen tokens (spec §4.1.1: bij refresh + periodieke sweep). */
  public int sweep(Instant now) {
    return tokens.deleteExpiredBefore(now);
  }

  /** Revoket alle actieve tokens van user + huishouden (lid-verwijdering, rolwijziging). */
  public void revokeAll(UUID userId, UUID householdId, Instant now) {
    for (RefreshToken active : tokens.findActiveByUserIdAndHouseholdId(userId, householdId)) {
      tokens.save(active.revoke(now));
    }
  }

  private String newToken() {
    byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  /** SHA-256-hex van de plaintext (public: alleen voor testverificatie "DB bewaart hash"). */
  public static String sha256(String plaintext) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(plaintext.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 niet beschikbaar", e);
    }
  }

  /** Nieuw uitgedeeld refresh-token (plaintext, eenmalig zichtbaar). */
  public record Issued(String value, java.time.Instant expiresAt) {}

  /** Roteer-resultaat: wie mag een nieuwe access-token krijgen. */
  public record Rotation(UUID userId, UUID householdId) {}
}
