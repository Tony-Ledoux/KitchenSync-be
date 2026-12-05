package com.kitchensync.auth.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port voor invite-persistentie. Filtert altijd op householdId (tenant-isolatie). */
public interface InviteRepository {

  Invite save(Invite invite);

  Optional<Invite> findByToken(String token);

  /** Openstaande (PENDING, niet verlopen) uitnodigingen van één huishouden. */
  List<Invite> findPendingByHouseholdId(UUID householdId);

  List<Invite> findByHouseholdId(UUID householdId);
}
