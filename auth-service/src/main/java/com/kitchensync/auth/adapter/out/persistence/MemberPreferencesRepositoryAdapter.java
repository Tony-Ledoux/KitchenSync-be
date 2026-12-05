package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.MemberPreferences;
import com.kitchensync.auth.domain.MemberPreferencesRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Adapter: implementeert het domein-port {@link MemberPreferencesRepository} op Spring Data.
 * Tenant-isolatie: alle queries filteren op householdId (ArchUnit-regel 4).
 */
@Component
public class MemberPreferencesRepositoryAdapter implements MemberPreferencesRepository {

  private final SpringDataMemberPreferencesJpaRepo jpa;

  public MemberPreferencesRepositoryAdapter(SpringDataMemberPreferencesJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public MemberPreferences save(MemberPreferences preferences) {
    MemberPreferencesEntity entity =
        new MemberPreferencesEntity(
            preferences.userId(),
            preferences.householdId(),
            preferences.allergens(),
            preferences.preferences(),
            preferences.dislikes());
    return toDomain(jpa.save(entity));
  }

  @Override
  public Optional<MemberPreferences> findByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    return jpa.findByUserIdAndHouseholdId(userId, householdId)
        .map(MemberPreferencesRepositoryAdapter::toDomain);
  }

  private static MemberPreferences toDomain(MemberPreferencesEntity entity) {
    return new MemberPreferences(
        entity.getUserId(),
        entity.getHouseholdId(),
        entity.getAllergens(),
        entity.getPreferences(),
        entity.getDislikes());
  }
}
