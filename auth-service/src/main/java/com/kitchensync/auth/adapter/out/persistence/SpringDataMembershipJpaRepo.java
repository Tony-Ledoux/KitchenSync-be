package com.kitchensync.auth.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor MembershipEntity. */
public interface SpringDataMembershipJpaRepo extends JpaRepository<MembershipEntity, UUID> {

  List<MembershipEntity> findByHouseholdId(UUID householdId);

  List<MembershipEntity> findByUserId(UUID userId);

  Optional<MembershipEntity> findByUserIdAndHouseholdId(UUID userId, UUID householdId);

  boolean existsByUserIdAndHouseholdId(UUID userId, UUID householdId);

  void deleteByUserIdAndHouseholdId(UUID userId, UUID householdId);
}
