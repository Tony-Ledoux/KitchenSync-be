package com.kitchensync.auth.adapter.out.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor HouseholdEntity. */
public interface SpringDataHouseholdJpaRepo extends JpaRepository<HouseholdEntity, UUID> {}
