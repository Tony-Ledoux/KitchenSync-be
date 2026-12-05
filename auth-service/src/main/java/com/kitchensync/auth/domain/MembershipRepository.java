package com.kitchensync.auth.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port voor lidmaatschap-persistentie. Filtert altijd op householdId (tenant-isolatie). */
public interface MembershipRepository {

  Membership save(Membership membership);

  List<Membership> findByHouseholdId(UUID householdId);

  List<Membership> findByUserId(UUID userId);

  Optional<Membership> findByUserIdAndHouseholdId(UUID userId, UUID householdId);

  boolean existsByUserIdAndHouseholdId(UUID userId, UUID householdId);

  void deleteByUserIdAndHouseholdId(UUID userId, UUID householdId);
}
