package com.kitchensync.auth.adapter.out.persistence;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Auth-household-check-cache (spec §5.4 laag 3): Caffeine in-process, TTL configureerbaar via
 * {@code CACHE_TTL_SECONDS} (default 300). Decorates de Spring Data-implementatie; het domein
 * blijft pul (geen cache-imports). Verversing is lazy via TTL-verloop (bewuste afweging §5.4: geen
 * invalidatie-events over de servicegrens).
 */
@Component
@Primary
public class CachedHouseholdCheckAdapter implements MembershipRepository {

  private final MembershipRepository delegate;
  private final Cache<String, Optional<Boolean>> cache;

  public CachedHouseholdCheckAdapter(
      @Qualifier("springDataMembershipRepository") MembershipRepository delegate,
      @Value("${auth.cache.household-check-ttl-seconds:300}") long ttlSeconds) {
    this.delegate = delegate;
    this.cache =
        Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(Math.max(ttlSeconds, 0)))
            .maximumSize(10_000)
            .build();
  }

  /** Hotpath-check: "wat mag user X uit huishouden Y zien" — key {@code userId:householdId}. */
  public boolean isMember(UUID userId, UUID householdId) {
    String key = userId + ":" + householdId;
    Optional<Boolean> cached =
        cache.get(
            key, k -> Optional.of(delegate.existsByUserIdAndHouseholdId(userId, householdId)));
    return cached.orElse(false);
  }

  /** Verwijdert één entry (na een mutatie binnen dezelfde request). */
  public void invalidate(UUID userId, UUID householdId) {
    cache.invalidate(userId + ":" + householdId);
  }

  @Override
  public Membership save(Membership membership) {
    Membership saved = delegate.save(membership);
    invalidate(membership.userId(), membership.householdId());
    return saved;
  }

  @Override
  public List<Membership> findByHouseholdId(UUID householdId) {
    return delegate.findByHouseholdId(householdId);
  }

  @Override
  public List<Membership> findByUserId(UUID userId) {
    return delegate.findByUserId(userId);
  }

  @Override
  public Optional<Membership> findByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    return delegate.findByUserIdAndHouseholdId(userId, householdId);
  }

  @Override
  public boolean existsByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    return isMember(userId, householdId);
  }

  @Override
  public void deleteByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    delegate.deleteByUserIdAndHouseholdId(userId, householdId);
    invalidate(userId, householdId);
  }
}
