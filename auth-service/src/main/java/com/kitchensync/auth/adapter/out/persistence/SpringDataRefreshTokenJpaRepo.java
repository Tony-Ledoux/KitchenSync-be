package com.kitchensync.auth.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor RefreshTokenEntity. */
public interface SpringDataRefreshTokenJpaRepo extends JpaRepository<RefreshTokenEntity, UUID> {

  Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

  List<RefreshTokenEntity> findByUserIdAndHouseholdIdAndRevokedAtIsNullAndExpiresAtAfter(
      UUID userId, UUID householdId, Instant now);

  int deleteByExpiresAtBefore(Instant cutoff);
}
