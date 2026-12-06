package com.kitchensync.recipe.domain;

import java.math.BigDecimal;

/**
 * Ingredient van een recept (spec §3.4: recipe_ingredients met product_ean13, quantity, unit). De
 * ean13 verwijst naar de (effectieve) productcatalogus van inventory-service — recepten verwijzen
 * dus naar bestaande producten, nooit naar losse tekst.
 */
public record RecipeIngredient(String productEan13, BigDecimal quantity, String unit) {

  public RecipeIngredient {
    if (productEan13 == null || !productEan13.matches("\\d{13}")) {
      throw new IllegalArgumentException(
          "Ingredient verwijst naar een product via EAN-13 (13 cijfers)");
    }
    if (quantity == null || quantity.signum() <= 0) {
      throw new IllegalArgumentException("quantity moet groter zijn dan 0");
    }
    if (unit == null || unit.isBlank()) {
      throw new IllegalArgumentException("unit is verplicht");
    }
  }
}
