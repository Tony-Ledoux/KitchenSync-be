package com.kitchensync.recipe.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port voor recept-persistentie (spec §3.4). Filtert altijd op de effectieve catalogus: GLOBAL +
 * eigen HOUSEHOLD + eigen PENDING (tenant-isolatie, ArchUnit-regel 4).
 */
public interface RecipeRepository {

  Recipe save(Recipe recipe);

  Optional<Recipe> findById(UUID id);

  /**
   * Effectieve catalogus-query (spec §3.4): GLOBAL + eigen HOUSEHOLD + eigen PENDING. Optionele
   * filters: tag (genormaliseerd, uppercase) en scope. Het allergeen-filter (spec §4.4) komt in de
   * applicatielaag via een inventory-client — de repository kent geen product-allergenen.
   */
  List<Recipe> findEffective(UUID householdId, String tag, Scope scope, int page, int size);

  long countEffective(UUID householdId, String tag, Scope scope);

  /** Alle PENDING recepten (admin submit-queue, spec §4.2). */
  List<Recipe> findPending();

  /** Alle recepten (idempotent-check in de seed-runner; tenant-vrij, intern gebruik). */
  List<Recipe> findAll();
}
