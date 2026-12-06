package com.kitchensync.recipe.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
import com.kitchensync.recipe.domain.Rating;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.RatingSummary;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integratietest voor rating-persistentie op echte MySQL (Testcontainers, slice 4b): roundtrip +
 * het read-model-summary (gemiddelde + aantal, gebruikersbeslissing fase 4). Ratings hebben een FK
 * naar recipes (spec-migratie) — de tests maken dus eerst een echt recept aan.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class RatingRepositoryAdapterTest {

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
  }

  @Autowired private RatingRepository ratings;
  @Autowired private RecipeRepository recipes;

  private UUID bestaandRecept() {
    return recipes
        .save(
            Recipe.createHousehold(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Getest recept",
                null,
                2,
                List.of(new RecipeIngredient("8712345678906", new BigDecimal("2"), "stk")),
                Set.of()))
        .id();
  }

  @Test
  void savedRatingShowsUpInSummary() {
    UUID recipeId = bestaandRecept();
    Rating saved =
        ratings.save(new Rating(UUID.randomUUID(), recipeId, UUID.randomUUID(), 4, "Lekker"));

    RatingSummary summary = ratings.findSummaryByRecipeId(recipeId).orElseThrow();

    assertThat(summary.recipeId()).isEqualTo(saved.recipeId());
    assertThat(summary.count()).isEqualTo(1);
    assertThat(summary.averageScore()).isEqualTo(4.0);
  }

  @Test
  void summaryIsEmptyWithoutRatings() {
    Optional<RatingSummary> summary = ratings.findSummaryByRecipeId(UUID.randomUUID());

    assertThat(summary).isEmpty();
  }

  @Test
  void summaryAveragesMultipleRatings() {
    UUID recipeId = bestaandRecept();
    ratings.save(new Rating(UUID.randomUUID(), recipeId, UUID.randomUUID(), 4, null));
    ratings.save(new Rating(UUID.randomUUID(), recipeId, UUID.randomUUID(), 5, "Top"));

    RatingSummary summary = ratings.findSummaryByRecipeId(recipeId).orElseThrow();

    assertThat(summary.recipeId()).isEqualTo(recipeId);
    assertThat(summary.count()).isEqualTo(2);
    assertThat(summary.averageScore()).isEqualTo(4.5);
  }
}
