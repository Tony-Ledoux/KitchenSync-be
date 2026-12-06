package com.kitchensync.menu.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port voor menu-persistentie (spec §3.5). Alle queries zijn tenant-scoped (householdId) —
 * ArchUnit-dekking + isolatietest per methode (AGENTS §8.5-patroon).
 */
public interface MenuRepository {

  Menu save(Menu menu);

  Optional<Menu> findById(UUID id, UUID householdId);

  /** Het actieve menu van dit huishouden voor deze week (唯一; uniek index)。 */
  Optional<Menu> findByHouseholdAndWeekStart(UUID householdId, LocalDate weekStart);

  /** Menu-id's die dit huishouden deze maand(al) heeft (variatie-scoring, spec §5.2). */
  List<UUID> recipeIdsUsedThisMonth(UUID householdId);

  void delete(UUID id, UUID householdId);
}
