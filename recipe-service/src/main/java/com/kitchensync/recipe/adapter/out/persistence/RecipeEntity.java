package com.kitchensync.recipe.adapter.out.persistence;

import com.kitchensync.recipe.domain.Scope;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * JPA-entity voor recipes (spec §3.4). Ingredienten en tags zijn @ElementCollection's op de
 * tabellen recipe_ingredients respectievelijk recipe_tags (exacte schemanamen uit de Flyway-
 * migratie). Fetch=EAGER: het recept is een klein aggregate en de adapters mappen buiten een
 * transactie (geen LazyInitializationException; de catalogus is klein — laag-2-cache folgt er
 * bovenop, slice 4i).
 */
@Entity
@Table(name = "recipes")
public class RecipeEntity {

  @Id private UUID id;

  @Column(nullable = false, length = 255)
  private String name;

  @Column(length = 1000)
  private String description;

  @Column(nullable = false)
  private int servings;

  @Column(name = "is_ai_generated", nullable = false)
  private boolean aiGenerated;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Scope scope;

  @Column(name = "owner_household_id")
  private UUID ownerHouseholdId;

  @Column(name = "submitted_by_user_id")
  private UUID submittedByUserId;

  @Column(name = "submitted_at")
  private Instant submittedAt;

  @Column(name = "rejection_reason", length = 500)
  private String rejectionReason;

  @Column(name = "forked_from_recipe_id")
  private UUID forkedFromRecipeId;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "recipe_ingredients", joinColumns = @JoinColumn(name = "recipe_id"))
  private Set<RecipeIngredientEmbeddable> ingredients = new LinkedHashSet<>();

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "recipe_tags", joinColumns = @JoinColumn(name = "recipe_id"))
  @Column(name = "tag", length = 64)
  private Set<String> tags = new LinkedHashSet<>();

  protected RecipeEntity() {}

  public RecipeEntity(
      UUID id,
      String name,
      String description,
      int servings,
      boolean aiGenerated,
      Scope scope,
      UUID ownerHouseholdId,
      UUID submittedByUserId,
      Instant submittedAt,
      String rejectionReason,
      UUID forkedFromRecipeId) {
    this.id = id;
    this.name = name;
    this.description = description;
    this.servings = servings;
    this.aiGenerated = aiGenerated;
    this.scope = scope;
    this.ownerHouseholdId = ownerHouseholdId;
    this.submittedByUserId = submittedByUserId;
    this.submittedAt = submittedAt;
    this.rejectionReason = rejectionReason;
    this.forkedFromRecipeId = forkedFromRecipeId;
  }

  public void setIngredients(Set<RecipeIngredientEmbeddable> ingredients) {
    this.ingredients = ingredients;
  }

  public void setTags(Set<String> tags) {
    this.tags = tags;
  }

  public UUID getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public int getServings() {
    return servings;
  }

  public boolean isAiGenerated() {
    return aiGenerated;
  }

  public Scope getScope() {
    return scope;
  }

  public UUID getOwnerHouseholdId() {
    return ownerHouseholdId;
  }

  public UUID getSubmittedByUserId() {
    return submittedByUserId;
  }

  public Instant getSubmittedAt() {
    return submittedAt;
  }

  public String getRejectionReason() {
    return rejectionReason;
  }

  public UUID getForkedFromRecipeId() {
    return forkedFromRecipeId;
  }

  public Set<RecipeIngredientEmbeddable> getIngredients() {
    return ingredients;
  }

  public Set<String> getTags() {
    return tags;
  }
}
