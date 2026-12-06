package com.kitchensync.shoppinglist.application;

import java.util.List;
import java.util.UUID;

/**
 * Poort naar recipe-service (fase 5, directe REST — geen broker, AGENTS §2): ingredient-EAN's per
 * recept, zodat de lijst-generatie "menu − voorraad" kan rekenen (spec §4.6). Stub in tests.
 */
public interface RecipeClient {

  /** EAN's van de ingredienten van dit recept (leeg als het recept onbekend is). */
  List<String> ingredientEans(UUID recipeId, UUID householdId);
}
