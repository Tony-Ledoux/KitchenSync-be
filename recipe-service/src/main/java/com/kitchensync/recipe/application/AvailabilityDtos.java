package com.kitchensync.recipe.application;

import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import java.util.List;

/** DTO's van slice 4f: available-scoring (spec §4.4) + AI-generatie-fallback (§5.3). */
public final class AvailabilityDtos {

  private AvailabilityDtos() {}

  /**
   * Recept + scoring t.o.v. de huidige voorraad (default V3): {@code matched} = ingredienten in
   * voorraad, {@code missing} = ingredienten niet in voorraad, {@code coverage} =
   * matched/(matched+missing) in [0,1].
   */
  public record AvailableRecipe(
      RecipeResponse recipe, List<String> matched, List<String> missing, double coverage) {}

  /** Antwoord op GET /api/recipes/available: gerangschikte recepten (coverage dalend). */
  public record AvailablePage(List<AvailableRecipe> recipes, long total) {}

  /**
   * Metadata van POST /api/recipes/generate (default V4: geen HTTP 409 — het bestaande beste recept
   * komt met 200 terug + deze metadata).
   */
  public record GenerationMetadata(
      boolean performed, String reason, String fallbackRecipeId, String message) {}

  /** Antwoord op POST /api/recipes/generate: het (bestaande) recept + generatie-metadata. */
  public record GenerateResponse(RecipeResponse recipe, GenerationMetadata generation) {}
}
