package com.kitchensync.recipe.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Embeddable voor één ingredient-rij (spec §3.4: recipe_ingredients). De {@code equals}/ {@code
 * hashCode} over alle velden maken Set-semantiek mogelijk in RecipeEntity (één keer per product per
 * recept — ook als DB-invariant afgedwongen via de PK).
 */
@Embeddable
public class RecipeIngredientEmbeddable {

  @Column(name = "product_ean13", nullable = false, length = 13)
  private String productEan13;

  @Column(nullable = false, precision = 10, scale = 3)
  private BigDecimal quantity;

  @Column(nullable = false, length = 32)
  private String unit;

  protected RecipeIngredientEmbeddable() {}

  public RecipeIngredientEmbeddable(String productEan13, BigDecimal quantity, String unit) {
    this.productEan13 = productEan13;
    this.quantity = quantity;
    this.unit = unit;
  }

  public String getProductEan13() {
    return productEan13;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public String getUnit() {
    return unit;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof RecipeIngredientEmbeddable other)) {
      return false;
    }
    return Objects.equals(productEan13, other.productEan13)
        && Objects.equals(quantity, other.quantity)
        && Objects.equals(unit, other.unit);
  }

  @Override
  public int hashCode() {
    return Objects.hash(productEan13, quantity, unit);
  }
}
