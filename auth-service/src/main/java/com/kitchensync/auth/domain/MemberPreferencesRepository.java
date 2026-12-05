package com.kitchensync.auth.domain;

import java.util.Optional;
import java.util.UUID;

/** Port voor member-preferences-persistentie. Filtert altijd op householdId (tenant-isolatie). */
public interface MemberPreferencesRepository {

  MemberPreferences save(MemberPreferences preferences);

  Optional<MemberPreferences> findByUserIdAndHouseholdId(UUID userId, UUID householdId);
}
