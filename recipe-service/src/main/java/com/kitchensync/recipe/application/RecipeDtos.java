package com.kitchensync.recipe.application;

import com.kitchensync.recipe.domain.Scope;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * DTO's van de recepten-API (slice 4d). Records; immutable. Zelfde conventie als inventory {@code
 * CatalogDtos} (geen {@code @JsonProperty} nodig — de records serialiseren/deserialiseren via de
 * Boot-BOM-Jackson met {@code -parameters}).
 */
public final class RecipeDtos {

  private RecipeDtos() {}

  /**
   * POST /api/recipes — handmatig recept → eigen HOUSEHOLD-entry (spec §4.4). {@code name}, {@code
   * servings} (≥1) en minimaal één ingredient zijn verplicht (domein-validatie + applicatie-check);
   * {@code description} en {@code tags} zijn optioneel.
   */
  public record CreateRecipeRequest(
      String name,
      String description,
      int servings,
      List<IngredientDto> ingredients,
      Set<String> tags) {}

  /** Ingredient in een request/response — verwijst naar het product via EAN-13 (spec §3.4). */
  public record IngredientDto(String productEan13, BigDecimal quantity, String unit) {}

  /**
   * Recept-weergave (list + detail + mutaties). Het rating-summary toont het gemiddelde + aantal
   * beoordelingen (gebruikersbeslissing fase 4); {@code averageScore} is null zolang er geen
   * ratings zijn.
   */
  public record RecipeResponse(
      UUID id,
      String name,
      String description,
      int servings,
      boolean aiGenerated,
      Scope scope,
      UUID ownerHouseholdId,
      List<IngredientDto> ingredients,
      Set<String> tags,
      Double averageScore,
      long ratingCount,
      UUID submittedByUserId,
      Instant submittedAt,
      String rejectionReason,
      UUID forkedFromRecipeId) {}

  /** Paginatie-huls voor GET /api/recipes (vorm als inventory {@code ProductPage}). */
  public record RecipePage(List<RecipeResponse> recipes, long total, int page, int size) {}
}
