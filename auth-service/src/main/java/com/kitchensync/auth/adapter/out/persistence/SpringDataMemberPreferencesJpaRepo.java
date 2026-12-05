package com.kitchensync.auth.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor MemberPreferencesEntity. */
public interface SpringDataMemberPreferencesJpaRepo
    extends JpaRepository<MemberPreferencesEntity, MemberPreferencesEntity.Pk> {

  Optional<MemberPreferencesEntity> findByUserIdAndHouseholdId(UUID userId, UUID householdId);
}
