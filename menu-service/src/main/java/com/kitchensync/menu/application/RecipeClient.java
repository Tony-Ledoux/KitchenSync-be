package com.kitchensync.menu.application;

import java.util.List;
import java.util.UUID;

/**
 * Poort naar recipe-service (patroon InventoryClient recipe 4f). Levert de recepten voor de
 * menu-selectie: alle effectieve recepten ({@code /internal/recipes/search?ingredients=} zonder
 * filter = de hele catalogus) en de ingredient-EAN's per recept (voor scoring/allergeen-filter).
 */
public interface RecipeClient {

  /** Effectieve recepten van het huishouden (GLOBAL + eigen), met ingredienten + tags. */
  List<RecipeSummary> effectiveRecipes(UUID householdId);

  /** Read-model: één recept zoals de menu-engine het nodig heeft. */
  record RecipeSummary(
      UUID id, String name, List<String> ingredientEans, List<String> tags, Integer servings) {}
}
