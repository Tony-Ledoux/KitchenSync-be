package com.kitchensync.auth.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port voor dependent-persistentie. Filtert altijd op householdId (tenant-isolatie). */
public interface DependentRepository {

  Dependent save(Dependent dependent);

  Optional<Dependent> findByIdAndHouseholdId(UUID id, UUID householdId);

  List<Dependent> findByHouseholdId(UUID householdId);

  void deleteByIdAndHouseholdId(UUID id, UUID householdId);
}
