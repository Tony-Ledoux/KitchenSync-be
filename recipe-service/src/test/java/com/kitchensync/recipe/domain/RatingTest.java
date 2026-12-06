package com.kitchensync.recipe.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domein-tests voor Rating + RatingSummary (spec §3.4). Geen mocks, geen Spring. */
class RatingTest {

  private static final UUID RECIPE = UUID.randomUUID();
  private static final UUID HH = UUID.randomUUID();

  @Test
  void validRatingIsAccepted() {
    Rating rating = new Rating(UUID.randomUUID(), RECIPE, HH, 4, "Lekker, snel");

    assertThat(rating.score()).isEqualTo(4);
    assertThat(rating.comment()).isEqualTo("Lekker, snel");
    assertThat(rating.recipeId()).isEqualTo(RECIPE);
    assertThat(rating.householdId()).isEqualTo(HH);
  }

  @Test
  void commentIsOptional() {
    Rating rating = new Rating(UUID.randomUUID(), RECIPE, HH, 5, null);

    assertThat(rating.comment()).isNull();
  }

  @Test
  void scoreBelowOneIsRejected() {
    assertThatThrownBy(() -> new Rating(UUID.randomUUID(), RECIPE, HH, 0, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("score");
  }

  @Test
  void scoreAboveFiveIsRejected() {
    assertThatThrownBy(() -> new Rating(UUID.randomUUID(), RECIPE, HH, 6, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("score");
  }

  @Test
  void missingIdsAreRejected() {
    assertThatThrownBy(() -> new Rating(null, RECIPE, HH, 3, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Rating(UUID.randomUUID(), null, HH, 3, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Rating(UUID.randomUUID(), RECIPE, null, 3, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // --- RatingSummary (read-model voor het recept-detail) ---

  @Test
  void summaryHoldsAverageAndCount() {
    RatingSummary summary = new RatingSummary(RECIPE, 3.5, 2);

    assertThat(summary.recipeId()).isEqualTo(RECIPE);
    assertThat(summary.averageScore()).isEqualTo(3.5);
    assertThat(summary.count()).isEqualTo(2);
  }

  @Test
  void summaryWithoutRatingsIsRejected() {
    assertThatThrownBy(() -> new RatingSummary(RECIPE, 0, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("één rating");
  }
}
