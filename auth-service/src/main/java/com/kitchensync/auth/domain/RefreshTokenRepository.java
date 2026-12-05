package com.kitchensync.auth.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port voor refresh-token-persistentie.
 *
 * <p>Lookup gebeurt op {@code tokenHash} (nooit op de plaintext) en alle queries zijn bound aan
 * {@code userId + householdId} (tenant-bewaking, spec §4.1.1).
 */
public interface RefreshTokenRepository {

  RefreshToken save(RefreshToken token);

  /** Zoekt op hash — de plaintext-token wordt door de application-laag gehasht vóór deze call. */
  Optional<RefreshToken> findByTokenHash(String tokenHash);

  /** Alle niet-verlopen, niet-ge revokete tokens van één user in één huishouden. */
  List<RefreshToken> findActiveByUserIdAndHouseholdId(UUID userId, UUID householdId);

  /** Lazy opschonen (spec §4.1.1): verwijdert tokens die vóór {@code now} verlopen. */
  int deleteExpiredBefore(Instant now);
}
