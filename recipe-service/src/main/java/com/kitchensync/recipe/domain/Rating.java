package com.kitchensync.recipe.domain;

import java.util.UUID;

/**
 * Beoordeling van één huishouden aan één recept (spec §3.4: ratings met score 1-5 + optionele
 * comment). Immutable waarde-object; de use-case beslist of een bestaande rating per huishouden
 * overschreven wordt (4e).
 */
public record Rating(UUID id, UUID recipeId, UUID householdId, int score, String comment) {

  public Rating {
    if (id == null) {
      throw new IllegalArgumentException("Rating.id is verplicht");
    }
    if (recipeId == null) {
      throw new IllegalArgumentException("Rating.recipeId is verplicht");
    }
    if (householdId == null) {
      throw new IllegalArgumentException("Rating.householdId is verplicht");
    }
    if (score < 1 || score > 5) {
      throw new IllegalArgumentException("score moet tussen 1 en 5 liggen");
    }
  }
}
