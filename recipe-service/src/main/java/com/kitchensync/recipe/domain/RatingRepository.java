package com.kitchensync.recipe.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Port voor rating-persistentie (spec §3.4). {@code findSummaryByRecipeId} levert het gemiddelde +
 * aantal voor het recept-detail (gebruikersbeslissing fase 4; aggregateert over ALLE rating-rijen —
 * V1-override dec 2026); {@code Optional.empty()} als er nog geen ratings zijn.
 */
public interface RatingRepository {

  Rating save(Rating rating);

  Optional<RatingSummary> findSummaryByRecipeId(UUID recipeId);
}
