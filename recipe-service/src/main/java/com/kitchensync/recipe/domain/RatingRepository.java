package com.kitchensync.recipe.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Port voor rating-persistentie (spec §3.4). {@code findSummaryByRecipeId} levert het gemiddelde +
 * aantal voor het recept-detail (gebruikersbeslissing fase 4); {@code Optional.empty()} als er nog
 * geen ratings zijn.
 */
public interface RatingRepository {

  Rating save(Rating rating);

  /**
   * Bestaande rating van één huishouden aan één recept — input voor de upsert-semantiek
   * (gebruikersbeslissing V1, docs/open-questions-fase4-5.md): {@code Optional.empty()} als het
   * huishouden het recept nog niet heeft beoordeeld.
   */
  Optional<Rating> findByRecipeIdAndHouseholdId(UUID recipeId, UUID householdId);

  Optional<RatingSummary> findSummaryByRecipeId(UUID recipeId);
}
