package com.kitchensync.recipe.domain;

import java.util.UUID;

/**
 * Aggregate van alle ratings van één recept (gebruikersbeslissing fase 4: het recept-detail toont
 * de gemiddelde score + aantal beoordelingen). Bestaat alleen als er minimaal één rating is —
 * anders returnt de repository {@code Optional.empty()}.
 */
public record RatingSummary(UUID recipeId, double averageScore, long count) {

  public RatingSummary {
    if (recipeId == null) {
      throw new IllegalArgumentException("RatingSummary.recipeId is verplicht");
    }
    if (count < 1) {
      throw new IllegalArgumentException("RatingSummary vereist minimaal één rating");
    }
    if (averageScore < 1 || averageScore > 5) {
      throw new IllegalArgumentException("averageScore moet tussen 1 en 5 liggen");
    }
  }
}
