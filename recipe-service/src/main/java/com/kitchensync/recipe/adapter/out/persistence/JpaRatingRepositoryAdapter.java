package com.kitchensync.recipe.adapter.out.persistence;

import com.kitchensync.recipe.domain.Rating;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.RatingSummary;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Adapter: implementeert het domein-port {@link RatingRepository} op Spring Data/JPA. */
@Component
public class JpaRatingRepositoryAdapter implements RatingRepository {

  private final SpringDataRatingJpaRepo jpa;

  public JpaRatingRepositoryAdapter(SpringDataRatingJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public Rating save(Rating rating) {
    RatingEntity entity =
        new RatingEntity(
            rating.id(), rating.recipeId(), rating.householdId(), rating.score(), rating.comment());
    RatingEntity saved = jpa.save(entity);
    return new Rating(
        saved.getId(),
        saved.getRecipeId(),
        saved.getHouseholdId(),
        saved.getScore(),
        saved.getComment());
  }

  @Override
  public Optional<Rating> findByRecipeIdAndHouseholdId(UUID recipeId, UUID householdId) {
    return Optional.ofNullable(jpa.findByRecipeIdAndHouseholdId(recipeId, householdId))
        .map(
            entity ->
                new Rating(
                    entity.getId(),
                    entity.getRecipeId(),
                    entity.getHouseholdId(),
                    entity.getScore(),
                    entity.getComment()));
  }

  @Override
  public Optional<RatingSummary> findSummaryByRecipeId(UUID recipeId) {
    List<Integer> scores = jpa.scoresByRecipeId(recipeId);
    if (scores.isEmpty()) {
      return Optional.empty();
    }
    double average = scores.stream().mapToInt(Integer::intValue).average().orElseThrow();
    return Optional.of(new RatingSummary(recipeId, average, scores.size()));
  }
}
