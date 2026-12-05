package com.kitchensync.auth.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kitchensync.auth.domain.MembershipRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Fase 2g — auth-household-check-cache (spec §5.4 laag 3): Caffeine in-process, TTL configurable.
 * Conform §5.4: de 2e gelijke aanroep raakt de underlying repository niet meer (aantal calls).
 */
class CachedHouseholdCheckAdapterTest {

  private final MembershipRepository delegate = mock(MembershipRepository.class);

  private CachedHouseholdCheckAdapter adapter(long ttlSeconds) {
    when(delegate.existsByUserIdAndHouseholdId(any(), any())).thenReturn(false);
    return new CachedHouseholdCheckAdapter(delegate, ttlSeconds);
  }

  @Test
  void secondIdenticalLookupDoesNotTouchTheRepository() {
    CachedHouseholdCheckAdapter adapter = adapter(300);
    UUID userId = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();

    assertThat(adapter.isMember(userId, householdId)).isFalse();
    assertThat(adapter.isMember(userId, householdId)).isFalse();

    verify(delegate, times(1)).existsByUserIdAndHouseholdId(userId, householdId);
  }

  @Test
  void differentKeysAreCachedSeparately() {
    CachedHouseholdCheckAdapter adapter = adapter(300);
    UUID userA = UUID.randomUUID();
    UUID userB = UUID.randomUUID();
    UUID household = UUID.randomUUID();

    when(delegate.existsByUserIdAndHouseholdId(userA, household)).thenReturn(true);

    assertThat(adapter.isMember(userA, household)).isTrue();
    assertThat(adapter.isMember(userB, household)).isFalse();

    verify(delegate, times(1)).existsByUserIdAndHouseholdId(userA, household);
    verify(delegate, times(1)).existsByUserIdAndHouseholdId(userB, household);
  }

  @Test
  void cacheCanBeDisabled() {
    CachedHouseholdCheckAdapter adapter = adapter(0);
    UUID userId = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();

    adapter.isMember(userId, householdId);
    adapter.isMember(userId, householdId);

    verify(delegate, times(2)).existsByUserIdAndHouseholdId(userId, householdId);
  }

  @Test
  void invalidateDropsTheEntry() {
    CachedHouseholdCheckAdapter adapter = adapter(300);
    UUID userId = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();

    adapter.isMember(userId, householdId);
    adapter.invalidate(userId, householdId);
    adapter.isMember(userId, householdId);

    verify(delegate, times(2)).existsByUserIdAndHouseholdId(userId, householdId);
  }

  @Test
  void deleteInvalidatesTheEntry() {
    CachedHouseholdCheckAdapter adapter = adapter(300);
    UUID userId = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();

    adapter.isMember(userId, householdId);
    adapter.deleteByUserIdAndHouseholdId(userId, householdId);
    adapter.isMember(userId, householdId); // cache is geleegd → delegate weer geraadpleegd

    verify(delegate, times(1)).deleteByUserIdAndHouseholdId(userId, householdId);
    verify(delegate, times(2)).existsByUserIdAndHouseholdId(userId, householdId);
  }
}
