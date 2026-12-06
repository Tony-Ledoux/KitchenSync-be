package com.kitchensync.recipe.application;

import com.kitchensync.recipe.application.RecipeDtos.CreateRecipeRequest;
import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeRepository;
import com.kitchensync.recipe.domain.Scope;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-cases voor de admin-recepten (spec §4.2, slice 4g): submit-queue (PENDING recepten), approve
 * (PENDING → GLOBAL, audit blijft), reject (PENDING → HOUSEHOLD + reden), directe GLOBAL-aanmaak
 * (catalogus-expansie) en GLOBAL-only wijzigen (PUT /admin/recipes/{id}, domein-{@code update(...)}
 * bestaat sinds 4a). De notification-flows (notify ADMIN/submitter) komen in fase 5 via
 * notification-service.
 */
@Service
public class AdminRecipeUseCases {

  private final RecipeRepository recipes;
  private final RatingRepository ratings;

  public AdminRecipeUseCases(RecipeRepository recipes, RatingRepository ratings) {
    this.recipes = recipes;
    this.ratings = ratings;
  }

  /** GET /admin/submissions/recipes — submit-queue (PENDING recepten). */
  public List<RecipeResponse> listSubmissions() {
    return recipes.findPending().stream().map(r -> toResponse(r)).toList();
  }

  /** POST /admin/submissions/recipes/{id}/approve — PENDING → GLOBAL (spec §4.2). */
  public RecipeResponse approve(UUID recipeId) {
    return toResponse(recipes.save(requirePending(recipeId).approve()));
  }

  /** POST /admin/submissions/recipes/{id}/reject — PENDING → HOUSEHOLD + reden. */
  public RecipeResponse reject(UUID recipeId, String reason) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("reason is verplicht bij reject");
    }
    return toResponse(recipes.save(requirePending(recipeId).reject(reason.trim())));
  }

  /** POST /admin/recipes — direct GLOBAL recept aanmaken (catalogus-expansie). */
  public RecipeResponse createGlobal(CreateRecipeRequest request) {
    if (request == null || request.name() == null || request.name().isBlank()) {
      throw new IllegalArgumentException("name is verplicht");
    }
    if (request.ingredients() == null || request.ingredients().isEmpty()) {
      throw new IllegalArgumentException("Een recept moet minimaal één ingredient bevatten");
    }
    Recipe recipe =
        Recipe.createGlobal(
            UUID.randomUUID(),
            request.name(),
            request.description(),
            request.servings(),
            toIngredients(request),
            request.tags() == null ? java.util.Set.of() : request.tags());
    return toResponse(recipes.save(recipe));
  }

  /** PUT /admin/recipes/{id} — GLOBAL recept wijzigen (domein beperkt update tot GLOBAL). */
  public RecipeResponse updateGlobal(UUID recipeId, CreateRecipeRequest request) {
    Recipe recipe = requireFound(recipeId);
    if (recipe.scope() != Scope.GLOBAL) {
      throw new RecipeApiException(
          "Alleen GLOBAL recepten kunnen door admin gewijzigd worden",
          RecipeApiException.Code.NOT_ALLOWED,
          422);
    }
    return toResponse(
        recipes.save(
            recipe.update(
                request.name(),
                request.description(),
                request.servings(),
                toIngredients(request),
                request.tags() == null ? java.util.Set.of() : request.tags())));
  }

  // --- Helpers ---

  private Recipe requireFound(UUID recipeId) {
    return recipes
        .findById(recipeId)
        .orElseThrow(
            () ->
                new RecipeApiException(
                    "Recept niet gevonden", RecipeApiException.Code.NOT_FOUND, 404));
  }

  private Recipe requirePending(UUID recipeId) {
    Recipe recipe = requireFound(recipeId);
    if (recipe.scope() != Scope.PENDING) {
      throw new RecipeApiException(
          "Alleen PENDING recepten staan in de submit-queue",
          RecipeApiException.Code.NOT_ALLOWED,
          422);
    }
    return recipe;
  }

  private static List<com.kitchensync.recipe.domain.RecipeIngredient> toIngredients(
      CreateRecipeRequest request) {
    return request.ingredients().stream()
        .map(
            i ->
                new com.kitchensync.recipe.domain.RecipeIngredient(
                    i.productEan13(), i.quantity(), i.unit()))
        .toList();
  }

  private RecipeResponse toResponse(Recipe recipe) {
    return RecipeUseCases.toResponse(recipe, ratings.findSummaryByRecipeId(recipe.id()));
  }
}
