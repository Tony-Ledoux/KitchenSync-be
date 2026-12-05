package com.kitchensync.auth.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor DependentEntity. */
public interface SpringDataDependentJpaRepo extends JpaRepository<DependentEntity, UUID> {

  Optional<DependentEntity> findByIdAndHouseholdId(UUID id, UUID householdId);

  List<DependentEntity> findByHouseholdId(UUID householdId);

  void deleteByIdAndHouseholdId(UUID id, UUID householdId);
}
