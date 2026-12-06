package com.kitchensync.recipe.application;

import com.kitchensync.recipe.domain.Rating;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.RatingSummary;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-case voor het beoordelen van recepten (slice 4e, spec §4.4). Semantiek: <b>meerdere ratings
 * per huishouden</b> (gebruikersoverride V1, dec 2026, docs/open-questions-fase4-5.md) — elke POST
 * maakt een nieuwe rating-rij; het gemiddelde/aantal aggregateert over ALLE rijen (het huishouden
 * kan multiple stems uitbrengen). Het recept moet effectief zijn voor het huishouden (404/403-
 * patroon, slice 4d).
 */
@Service
public class RatingUseCases {

  private final RecipeRepository recipes;
  private final RatingRepository ratings;

  public RatingUseCases(RecipeRepository recipes, RatingRepository ratings) {
    this.recipes = recipes;
    this.ratings = ratings;
  }

  /**
   * POST /api/recipes/{id}/ratings: elke POST maakt een nieuwe rating-rij (V1-override dec 2026:
   * meerdere stems per huishouden toegestaan; het summary aggregateert over alle rijen).
   *
   * @return de rating met het (bijgewerkte) summary van het recept (score 1-5 gevalideerd in het
   *     domein-record {@link Rating}; ongeldige score → 400 via de advice)
   */
  public RatingResult rate(UUID recipeId, UUID householdId, RateRequest request) {
    Recipe recipe =
        recipes
            .findById(recipeId)
            .orElseThrow(
                () ->
                    new RecipeApiException(
                        "Recept niet gevonden", RecipeApiException.Code.NOT_FOUND, 404));
    if (!recipe.isEffectiveFor(householdId)) {
      throw new RecipeApiException(
          "Geen toegang tot dit recept", RecipeApiException.Code.FORBIDDEN, 403);
    }
    if (request == null || request.score() == null) {
      throw new IllegalArgumentException("Een rating vereist een score (1-5)");
    }
    // Always-insert (V1-override): elke POST is een eigen stem — geen upsert-per-huishouden.
    Rating saved =
        ratings.save(
            new Rating(
                UUID.randomUUID(), recipeId, householdId, request.score(), request.comment()));
    RatingSummary summary =
        ratings
            .findSummaryByRecipeId(recipeId)
            .orElseThrow(
                () -> new IllegalStateException("Summary ontbreekt na het opslaan van een rating"));
    return new RatingResult(saved, summary);
  }

  /** Request van POST /api/recipes/{id}/ratings (score 1-5 + optionele comment). */
  public record RateRequest(Integer score, String comment) {}

  /** Antwoord van POST /api/recipes/{id}/ratings: de rating + het recept-summary. */
  public record RatingResponse(
      UUID id,
      UUID recipeId,
      UUID householdId,
      int score,
      String comment,
      double averageScore,
      long ratingCount) {}

  /**
   * Intern resultaat van de use-case (domein-records; de controller mapt naar {@link
   * RatingResponse}).
   */
  public record RatingResult(Rating rating, RatingSummary summary) {}
}
