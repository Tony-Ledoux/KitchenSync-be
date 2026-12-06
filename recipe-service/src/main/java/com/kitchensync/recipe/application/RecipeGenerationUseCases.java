package com.kitchensync.recipe.application;

import com.kitchensync.recipe.application.AvailabilityDtos.GenerateResponse;
import com.kitchensync.recipe.application.AvailabilityDtos.GenerationMetadata;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Slice 4f — {@code POST /api/recipes/generate} (spec §4.4/§5.3): AI-generatie → eigen
 * HOUSEHOLD-entry met {@code is_ai_generated=true}.
 *
 * <p><b>Zonder LLM</b> (default V4, docs/open-questions-fase4-5.md): HTTP 200 met het
 * <em>bestaande</em> best passende recept uit de catalogus (de {@link
 * RecipeAvailabilityUseCases}-logica) + metadata {@code performed=false, reason="no-llm"} — geen
 * gefingeerde recepten ("menu verwijst alleen naar catalogus", §5.3).
 *
 * <p><b>Met LLM</b> (later, fase 5-vormgeving): de LlmClient-levert een recept-idee; dit pad komt
 * zodra de LLM-adapter er is — de use-case blijft engine-agnostic.
 */
@Service
public class RecipeGenerationUseCases {

  private final RecipeRepository recipes;
  private final RatingRepository ratings;
  private final RecipeAvailabilityUseCases availability;
  private final LlmClient llm;

  public RecipeGenerationUseCases(
      RecipeRepository recipes,
      RatingRepository ratings,
      RecipeAvailabilityUseCases availability,
      LlmClient llm) {
    this.recipes = recipes;
    this.ratings = ratings;
    this.availability = availability;
    this.llm = llm;
  }

  public GenerateResponse generate(UUID householdId, List<String> itemIds) {
    // §5.3: zonder LLM het bestaande beste recept (coverage-logica, §4.4 available).
    try {
      llm.complete(
          "Je bent een receptassistent voor een huishoudelijke voedselapp.",
          "Genereer een recept-idee op basis van deze voorraad: " + itemIds);
      // LLM-pad: volgt in fase 5 (LLM-adapter + prompt-template conform AGENTS §6).
      throw new LlmClient.LlmUnavailableException("LLM-integratie volgt in fase 5", null);
    } catch (LlmClient.LlmUnavailableException e) {
      var page = availability.available(householdId, false, Set.of());
      if (page.recipes().isEmpty()) {
        throw new RecipeApiException(
            "Geen bestaand recept beschikbaar om terug te vallen op (§5.3)",
            RecipeApiException.Code.NOT_FOUND,
            404);
      }
      var best = page.recipes().getFirst();
      return new GenerateResponse(
          best.recipe(),
          new GenerationMetadata(
              false,
              "no-llm",
              best.recipe().id().toString(),
              "Zonder LLM: bestaand beste recept uit de catalogus teruggegeven (§5.3)"));
    }
  }

  /** Helper: nieuw AI-gegenereerd recept (scope=HOUSEHOLD, aiGenerated=true) opslaan. */
  Recipe saveAiGenerated(
      UUID householdId,
      String name,
      String description,
      int servings,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    Recipe recipe =
        Recipe.createAiGenerated(
            UUID.randomUUID(), householdId, name, description, servings, ingredients, tags);
    return recipes.save(recipe);
  }
}
