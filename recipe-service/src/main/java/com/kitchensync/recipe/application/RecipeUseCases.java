package com.kitchensync.recipe.application;

import com.kitchensync.recipe.application.RecipeDtos.CreateRecipeRequest;
import com.kitchensync.recipe.application.RecipeDtos.IngredientDto;
import com.kitchensync.recipe.application.RecipeDtos.RecipePage;
import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.RatingSummary;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import com.kitchensync.recipe.domain.Scope;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-cases voor de recepten-API (spec §4.4 + slice 4d):
 *
 * <ul>
 *   <li>effectieve catalogus (GLOBAL + eigen) met tag/scope-filter + paginatie; het detail toont
 *       het rating-gemiddelde + aantal (gebruikersbeslissing fase 4)
 *   <li>aanmaken handmatig recept (HOUSEHOLD)
 *   <li>submit-for-review (HOUSEHOLD → PENDING)
 *   <li>fork: GLOBAL → eigen HOUSEHOLD-entry (herkomst + aiGenerated blijven bewaard)
 * </ul>
 *
 * <p>Het allergeen-filter (spec §4.4) komt in slice 4f via de inventory-client — de repository kent
 * geen product-allergenen (default V2, docs/open-questions-fase4-5.md).
 */
@Service
public class RecipeUseCases {

  private final RecipeRepository recipes;
  private final RatingRepository ratings;

  public RecipeUseCases(RecipeRepository recipes, RatingRepository ratings) {
    this.recipes = recipes;
    this.ratings = ratings;
  }

  // --- Queries ---

  public RecipePage listEffective(UUID householdId, String tag, Scope scope, int page, int size) {
    List<RecipeResponse> content =
        recipes.findEffective(householdId, normalizeTag(tag), scope, page, size).stream()
            .map(recipe -> toResponse(recipe, ratingSummary(recipe.id())))
            .toList();
    long total = recipes.countEffective(householdId, normalizeTag(tag), scope);
    return new RecipePage(content, total, page, size);
  }

  public RecipeResponse getDetail(UUID recipeId, UUID householdId) {
    Recipe recipe = requireEffective(recipeId, householdId);
    return toResponse(recipe, ratingSummary(recipe.id()));
  }

  // --- Mutaties ---

  /** POST /api/recipes: nieuw handmatig recept → eigen HOUSEHOLD-entry (spec §4.4). */
  public RecipeResponse createHousehold(UUID householdId, CreateRecipeRequest request) {
    validateCreateRequest(request);
    Recipe recipe =
        Recipe.createHousehold(
            UUID.randomUUID(),
            householdId,
            request.name(),
            request.description(),
            request.servings(),
            toIngredients(request.ingredients()),
            request.tags() == null ? Set.of() : request.tags());
    Recipe saved = recipes.save(recipe);
    return toResponse(saved, ratingSummary(saved.id()));
  }

  /** POST /api/recipes/{id}/submit-for-review: HOUSEHOLD → PENDING (spec §4.4). */
  public RecipeResponse submitForReview(UUID recipeId, UUID householdId, UUID userId) {
    Recipe recipe = requireEffective(recipeId, householdId);
    if (recipe.scope() != Scope.HOUSEHOLD) {
      throw new RecipeApiException(
          "Alleen HOUSEHOLD-recepten kunnen ingediend ter goedkeuring",
          RecipeApiException.Code.NOT_ALLOWED,
          422);
    }
    Recipe saved = recipes.save(recipe.submitForReview(userId));
    return toResponse(saved, ratingSummary(saved.id()));
  }

  /**
   * POST /api/recipes/{id}/fork: GLOBAL → eigen HOUSEHOLD-entry (spec §4.4). Meerdere forks van
   * hetzelfde recept zijn toegestaan (recepten hebben geen EAN-uniek probleem — handoff fase 4).
   */
  public RecipeResponse fork(UUID recipeId, UUID householdId) {
    Recipe global = requireFound(recipeId);
    if (global.scope() != Scope.GLOBAL) {
      throw new RecipeApiException(
          "Alleen GLOBAL recepten kunnen geforkt worden", RecipeApiException.Code.NOT_ALLOWED, 422);
    }
    Recipe fork = Recipe.fork(UUID.randomUUID(), global, householdId);
    Recipe saved = recipes.save(fork);
    return toResponse(saved, ratingSummary(saved.id()));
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

  private Recipe requireEffective(UUID recipeId, UUID householdId) {
    Recipe recipe = requireFound(recipeId);
    if (!recipe.isEffectiveFor(householdId)) {
      throw new RecipeApiException(
          "Geen toegang tot dit recept", RecipeApiException.Code.FORBIDDEN, 403);
    }
    return recipe;
  }

  private Optional<RatingSummary> ratingSummary(UUID recipeId) {
    return ratings.findSummaryByRecipeId(recipeId);
  }

  private static void validateCreateRequest(CreateRecipeRequest request) {
    if (request.ingredients() == null || request.ingredients().isEmpty()) {
      throw new IllegalArgumentException("Een recept moet minimaal één ingredient bevatten");
    }
  }

  private static List<RecipeIngredient> toIngredients(List<IngredientDto> ingredients) {
    return ingredients.stream()
        .map(i -> new RecipeIngredient(i.productEan13(), i.quantity(), i.unit()))
        .toList();
  }

  /** Tags filtert de repository op genormaliseerde (uppercase) strings — domein-patroon 4a. */
  private static String normalizeTag(String tag) {
    return tag == null || tag.isBlank() ? null : tag.trim().toUpperCase(java.util.Locale.ROOT);
  }

  static RecipeResponse toResponse(Recipe recipe, Optional<RatingSummary> summary) {
    List<IngredientDto> ingredients =
        recipe.ingredients().stream()
            .map(i -> new IngredientDto(i.productEan13(), i.quantity(), i.unit()))
            .toList();
    Set<String> tags = recipe.tags();
    return new RecipeResponse(
        recipe.id(),
        recipe.name(),
        recipe.description(),
        recipe.servings(),
        recipe.aiGenerated(),
        recipe.scope(),
        recipe.ownerHouseholdId(),
        ingredients,
        tags,
        summary.map(RatingSummary::averageScore).orElse(null),
        summary.map(RatingSummary::count).orElse(0L),
        recipe.submittedByUserId(),
        recipe.submittedAt(),
        recipe.rejectionReason(),
        recipe.forkedFromRecipeId());
  }
}
