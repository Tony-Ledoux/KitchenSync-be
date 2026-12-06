package com.kitchensync.recipe.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data-repository voor RatingEntity. */
public interface SpringDataRatingJpaRepo extends JpaRepository<RatingEntity, UUID> {

  /**
   * Scores voor het read-model-summary (gemiddelde + aantal, gebruikersbeslissing fase 4). Bewust
   * {@code List<Integer>} i.p.v. een {@code (avg, count)}-tuple: de tuple-mapping van Hibernate 7
   * gedroeg zich verrassend (Object[1] i.p.v. Object[2] bij een lege resultset — slice 4b,
   * gemeten). Aggregatie in de adapter is goedkoper te verdedigen; ratings per recept zijn per
   * definitie few.
   */
  @Query("select r.score from RatingEntity r where r.recipeId = :recipeId")
  List<Integer> scoresByRecipeId(UUID recipeId);

  /** Upsert-input (slice 4e): bestaande rating van dit huishouden aan dit recept. */
  RatingEntity findByRecipeIdAndHouseholdId(UUID recipeId, UUID householdId);
}
