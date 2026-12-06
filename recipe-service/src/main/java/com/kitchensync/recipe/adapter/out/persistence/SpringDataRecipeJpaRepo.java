package com.kitchensync.recipe.adapter.out.persistence;

import com.kitchensync.recipe.domain.Scope;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Spring Data-repository voor RecipeEntity. De effectieve-catalogus-query (spec §3.4): GLOBAL +
 * eigen HOUSEHOLD + eigen PENDING, met optionele tag-/scope-filters (null = geen filter).
 */
public interface SpringDataRecipeJpaRepo extends JpaRepository<RecipeEntity, UUID> {

  String EFFECTIVE_WHERE =
      """
      (r.scope = com.kitchensync.recipe.domain.Scope.GLOBAL
          or r.ownerHouseholdId = :householdId)
        and (:tag is null or :tag member of r.tags)
        and (:scope is null or r.scope = :scope)
      """;

  @Query(
      value = "select r from RecipeEntity r where " + EFFECTIVE_WHERE,
      countQuery = "select count(r) from RecipeEntity r where " + EFFECTIVE_WHERE)
  Page<RecipeEntity> findEffectivePage(
      UUID householdId, String tag, Scope scope, Pageable pageable);

  @Query("select count(r) from RecipeEntity r where " + EFFECTIVE_WHERE)
  long countEffective(UUID householdId, String tag, Scope scope);

  /** Admin submit-queue (spec §4.2): alle PENDING recepten. */
  List<RecipeEntity> findByScope(Scope scope);
}
