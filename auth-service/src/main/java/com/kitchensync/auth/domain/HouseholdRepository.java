package com.kitchensync.auth.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port voor household-persistentie. Implementatie in adapter.out.persistence. */
public interface HouseholdRepository {

  Household save(Household household);

  Optional<Household> findById(UUID id);

  List<Household> findAllByIdIn(List<UUID> ids);
}
