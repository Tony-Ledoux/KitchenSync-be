package com.kitchensync.recipe.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** JPA-entity voor ratings (spec §3.4: score 1-5 + optionele comment). */
@Entity
@Table(name = "ratings")
public class RatingEntity {

  @Id private UUID id;

  @Column(name = "recipe_id", nullable = false)
  private UUID recipeId;

  @Column(name = "household_id", nullable = false)
  private UUID householdId;

  @Column(nullable = false)
  private int score;

  @Column(length = 500)
  private String comment;

  protected RatingEntity() {}

  public RatingEntity(UUID id, UUID recipeId, UUID householdId, int score, String comment) {
    this.id = id;
    this.recipeId = recipeId;
    this.householdId = householdId;
    this.score = score;
    this.comment = comment;
  }

  public UUID getId() {
    return id;
  }

  public UUID getRecipeId() {
    return recipeId;
  }

  public UUID getHouseholdId() {
    return householdId;
  }

  public int getScore() {
    return score;
  }

  public String getComment() {
    return comment;
  }
}
