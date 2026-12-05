package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.RefreshToken;
import com.kitchensync.auth.domain.RefreshTokenRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter: implementeert het domein-port {@link RefreshTokenRepository} op Spring Data. Bewaakt
 * alleen de SHA-256-hash — de plaintext-token verlaat de application-laag nooit (spec §4.1.1).
 */
@Component
public class RefreshTokenRepositoryAdapter implements RefreshTokenRepository {

  private final SpringDataRefreshTokenJpaRepo jpa;

  public RefreshTokenRepositoryAdapter(SpringDataRefreshTokenJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  @Transactional
  public RefreshToken save(RefreshToken token) {
    return toDomain(jpa.save(toEntity(token)));
  }

  @Override
  public Optional<RefreshToken> findByTokenHash(String tokenHash) {
    return jpa.findByTokenHash(tokenHash).map(RefreshTokenRepositoryAdapter::toDomain);
  }

  @Override
  public List<RefreshToken> findActiveByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    return jpa
        .findByUserIdAndHouseholdIdAndRevokedAtIsNullAndExpiresAtAfter(
            userId, householdId, Instant.now())
        .stream()
        .map(RefreshTokenRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public int deleteExpiredBefore(Instant cutoff) {
    return jpa.deleteByExpiresAtBefore(cutoff);
  }

  private static RefreshTokenEntity toEntity(RefreshToken token) {
    return new RefreshTokenEntity(
        token.id(),
        token.userId(),
        token.householdId(),
        token.tokenHash(),
        token.expiresAt(),
        token.revokedAt(),
        token.createdAt());
  }

  private static RefreshToken toDomain(RefreshTokenEntity entity) {
    return RefreshToken.restore(
        entity.getId(),
        entity.getUserId(),
        entity.getHouseholdId(),
        entity.getTokenHash(),
        entity.getExpiresAt(),
        entity.getCreatedAt(),
        entity.getRevokedAt());
  }
}
