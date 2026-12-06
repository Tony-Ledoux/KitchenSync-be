package com.kitchensync.shoppinglist.domain;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Port voor shopping-list-persistentie (spec §3.6). Alle queries zijn tenant-scoped (householdId) —
 * ArchUnit-dekking + isolatietest per methode (AGENTS §8.5-patroon).
 */
public interface ShoppingListRepository {

  ShoppingList save(ShoppingList list);

  Optional<ShoppingList> findById(UUID id, UUID householdId);

  /** De actieve lijst van dit huishouden voor deze week (唯一; uniek index). */
  Optional<ShoppingList> findByHouseholdAndWeekStart(UUID householdId, LocalDate weekStart);

  void delete(UUID id, UUID householdId);
}
