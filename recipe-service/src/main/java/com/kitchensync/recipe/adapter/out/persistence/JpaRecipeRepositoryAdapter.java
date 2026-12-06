package com.kitchensync.recipe.adapter.out.persistence;

import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import com.kitchensync.recipe.domain.Scope;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Adapter: implementeert het domein-port {@link RecipeRepository} op Spring Data/JPA. Mapping
 * immutable domein ↔ mutabele entity; de entity-collections (ingredients/tags) worden bij elke save
 * volledig vervangen (merge-semantiek — recepten zijn kleine aggregaten).
 *
 * <p>Let op: ingredient-<em>volgorde</em> is niet gegarandeerd (entity gebruikt Set; de DB-table
 * heeft geen order-kolom — het spec-schema §3.4 kent er ook geen). De API-mapper kan sorteren
 * indien nodig.
 */
@Component
@org.springframework.beans.factory.annotation.Qualifier("jpaRecipeRepositoryAdapter")
public class JpaRecipeRepositoryAdapter implements RecipeRepository {

  private final SpringDataRecipeJpaRepo jpa;

  public JpaRecipeRepositoryAdapter(SpringDataRecipeJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public Recipe save(Recipe recipe) {
    RecipeEntity entity = toEntity(recipe);
    return toDomain(jpa.save(entity));
  }

  @Override
  public Optional<Recipe> findById(UUID id) {
    return jpa.findById(id).map(JpaRecipeRepositoryAdapter::toDomain);
  }

  @Override
  public List<Recipe> findEffective(UUID householdId, String tag, Scope scope, int page, int size) {
    return jpa.findEffectivePage(householdId, tag, scope, PageRequest.of(page, size))
        .map(JpaRecipeRepositoryAdapter::toDomain)
        .getContent();
  }

  @Override
  public long countEffective(UUID householdId, String tag, Scope scope) {
    return jpa.countEffective(householdId, tag, scope);
  }

  @Override
  public List<Recipe> findPending() {
    return jpa.findByScope(Scope.PENDING).stream()
        .map(JpaRecipeRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Recipe> findAll() {
    return jpa.findAll().stream().map(JpaRecipeRepositoryAdapter::toDomain).toList();
  }

  private static RecipeEntity toEntity(Recipe recipe) {
    RecipeEntity entity =
        new RecipeEntity(
            recipe.id(),
            recipe.name(),
            recipe.description(),
            recipe.servings(),
            recipe.aiGenerated(),
            recipe.scope(),
            recipe.ownerHouseholdId(),
            recipe.submittedByUserId(),
            recipe.submittedAt(),
            recipe.rejectionReason(),
            recipe.forkedFromRecipeId());
    Set<RecipeIngredientEmbeddable> ingredients = new LinkedHashSet<>();
    for (RecipeIngredient ingredient : recipe.ingredients()) {
      ingredients.add(
          new RecipeIngredientEmbeddable(
              ingredient.productEan13(), ingredient.quantity(), ingredient.unit()));
    }
    entity.setIngredients(ingredients);
    entity.setTags(new LinkedHashSet<>(recipe.tags()));
    return entity;
  }

  private static Recipe toDomain(RecipeEntity entity) {
    List<RecipeIngredient> ingredients =
        entity.getIngredients().stream()
            .map(i -> new RecipeIngredient(i.getProductEan13(), i.getQuantity(), i.getUnit()))
            .toList();
    return Recipe.restore(
        entity.getId(),
        entity.getName(),
        entity.getDescription(),
        entity.getServings(),
        entity.isAiGenerated(),
        entity.getScope(),
        entity.getOwnerHouseholdId(),
        entity.getSubmittedByUserId(),
        entity.getSubmittedAt(),
        entity.getRejectionReason(),
        entity.getForkedFromRecipeId(),
        ingredients,
        new LinkedHashSet<>(entity.getTags()));
  }
}
