package com.kitchensync.recipe.application;

import com.kitchensync.recipe.application.AvailabilityDtos.AvailablePage;
import com.kitchensync.recipe.application.AvailabilityDtos.AvailableRecipe;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Slice 4f — {@code GET /api/recipes/available} (spec §4.4, altijd rule-based):
 *
 * <ul>
 *   <li>coverage-scoring t.o.v. de huidige voorraad (default V3): coverage =
 *       ingredienten-in-voorraad / totaal, dalend gerangschikt
 *   <li>{@code missingOnly=true} → alleen recepten ZONDER missende ingredienten ("nu te koken")
 *   <li>allergeen-filter (spec §4.4, default V2): recepten met een allergeen uit {@code
 *       avoidAllergens} vallen af — de allergeen-data komt via de inventory-client
 * </ul>
 */
@Service
public class RecipeAvailabilityUseCases {

  private final RecipeRepository recipes;
  private final RatingRepository ratings;
  private final InventoryClient inventory;

  public RecipeAvailabilityUseCases(
      RecipeRepository recipes, RatingRepository ratings, InventoryClient inventory) {
    this.recipes = recipes;
    this.ratings = ratings;
    this.inventory = inventory;
  }

  public AvailablePage available(
      UUID householdId, boolean missingOnly, Set<String> avoidAllergens) {
    List<Recipe> effective = recipes.findEffective(householdId, null, null, 0, 500);
    if (effective.isEmpty()) {
      return new AvailablePage(List.of(), 0);
    }

    List<String> eans =
        effective.stream()
            .flatMap(r -> r.ingredients().stream())
            .map(RecipeIngredient::productEan13)
            .distinct()
            .toList();
    List<String> stocked = inventory.stockedEans(householdId);
    Map<String, List<String>> allergenMap =
        avoidAllergens == null || avoidAllergens.isEmpty()
            ? Map.of()
            : inventory.allergensForEans(eans, householdId);

    List<AvailableRecipe> scored = new ArrayList<>();
    for (Recipe recipe : effective) {
      List<String> matched = new ArrayList<>();
      List<String> missing = new ArrayList<>();
      for (RecipeIngredient ingredient : recipe.ingredients()) {
        if (stocked.contains(ingredient.productEan13())) {
          matched.add(ingredient.productEan13());
        } else {
          missing.add(ingredient.productEan13());
        }
      }
      if (missingOnly && !missing.isEmpty()) {
        continue;
      }
      // Allergeen-filter (V2): recept afvallen als een ingredient een vermeden allergeen heeft.
      if (!avoidAllergens.isEmpty()
          && recipe.ingredients().stream()
              .anyMatch(
                  i -> {
                    List<String> allergens = allergenMap.get(i.productEan13());
                    return allergens != null
                        && allergens.stream().anyMatch(avoidAllergens::contains);
                  })) {
        continue;
      }
      double coverage = (double) matched.size() / (matched.size() + missing.size());
      scored.add(
          new AvailableRecipe(
              RecipeUseCases.toResponse(recipe, ratings.findSummaryByRecipeId(recipe.id())),
              matched,
              missing,
              coverage));
    }

    List<AvailableRecipe> sorted =
        scored.stream()
            .sorted(
                Comparator.comparingDouble(AvailableRecipe::coverage)
                    .reversed()
                    .thenComparing(r -> r.recipe().name()))
            .toList();
    return new AvailablePage(sorted, sorted.size());
  }
}
