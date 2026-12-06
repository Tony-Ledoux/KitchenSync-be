package com.kitchensync.recipe.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pure domein-tests voor Recipe (spec §3.4): scope-model, ingredient-validatie, tag-normalisatie en
 * de submit/approve/reject/fork/update-overgangen. Geen mocks, geen Spring (patroon inventory
 * {@code ProductTest}).
 */
class RecipeTest {

  private static final UUID HH_A = UUID.randomUUID();
  private static final UUID HH_B = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();

  private static final RecipeIngredient KIPFILET =
      new RecipeIngredient("5411188117297", new BigDecimal("0.3"), "kg");
  private static final RecipeIngredient UIEN =
      new RecipeIngredient("8712345678906", new BigDecimal("2"), "stk");

  /** Volle melk: GLOBAL catalogus-entry (spec §3.4). */
  private static Recipe pastaCarbonara() {
    return Recipe.createGlobal(
        UUID.randomUUID(),
        "Pasta Carbonara",
        "Klassieke Romeinse carbonara",
        2,
        List.of(KIPFILET, UIEN),
        Set.of("QUICK", "ITALIAN"));
  }

  private static Recipe handmatig(UUID householdId) {
    return Recipe.createHousehold(
        UUID.randomUUID(),
        householdId,
        "Knolselderijsoep",
        "Familierecept",
        4,
        List.of(UIEN),
        Set.of("VEGETARIAN"));
  }

  // --- Effectieve catalogus (spec §3.4: GLOBAL + eigen HOUSEHOLD + eigen PENDING) ---

  @Test
  void householdRecipeIsEffectiveOnlyForItsOwnerHousehold() {
    Recipe recipe = handmatig(HH_A);

    assertThat(recipe.isEffectiveFor(HH_A)).isTrue();
    assertThat(recipe.isEffectiveFor(HH_B)).isFalse();
  }

  @Test
  void globalRecipeIsEffectiveForEveryHousehold() {
    Recipe recipe = pastaCarbonara();

    assertThat(recipe.isEffectiveFor(HH_A)).isTrue();
    assertThat(recipe.isEffectiveFor(HH_B)).isTrue();
  }

  @Test
  void pendingRecipeIsEffectiveForItsOwnerHouseholdOnly() {
    Recipe recipe = handmatig(HH_A).submitForReview(USER);

    assertThat(recipe.isEffectiveFor(HH_A)).isTrue();
    assertThat(recipe.isEffectiveFor(HH_B)).isFalse();
  }

  // --- Creatie-scopes en flags ---

  @Test
  void createHouseholdSetsScopeAndAiFlagFalse() {
    Recipe recipe = handmatig(HH_A);

    assertThat(recipe.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(recipe.ownerHouseholdId()).isEqualTo(HH_A);
    assertThat(recipe.aiGenerated()).isFalse();
    assertThat(recipe.submittedByUserId()).isNull();
    assertThat(recipe.forkedFromRecipeId()).isNull();
  }

  @Test
  void createAiGeneratedSetsAiFlagTrue() {
    Recipe recipe =
        Recipe.createAiGenerated(
            UUID.randomUUID(), HH_A, "Restjes-pasta", "AI-voorstel", 2, List.of(UIEN), Set.of());

    assertThat(recipe.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(recipe.aiGenerated()).isTrue();
  }

  @Test
  void createGlobalHasNoOwner() {
    Recipe recipe = pastaCarbonara();

    assertThat(recipe.scope()).isEqualTo(Scope.GLOBAL);
    assertThat(recipe.ownerHouseholdId()).isNull();
  }

  // --- Validatie ---

  @Test
  void blankNameIsRejected() {
    assertThatThrownBy(
            () ->
                Recipe.createHousehold(
                    UUID.randomUUID(), HH_A, "  ", null, 2, List.of(UIEN), Set.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("name");
  }

  @Test
  void servingsBelowOneIsRejected() {
    assertThatThrownBy(
            () ->
                Recipe.createHousehold(
                    UUID.randomUUID(), HH_A, "Soep", null, 0, List.of(UIEN), Set.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("servings");
  }

  @Test
  void ingredientWithInvalidEanIsRejected() {
    assertThatThrownBy(() -> new RecipeIngredient("123", new BigDecimal("1"), "kg"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("EAN-13");
  }

  @Test
  void ingredientWithNonPositiveQuantityIsRejected() {
    assertThatThrownBy(() -> new RecipeIngredient("5411188117297", BigDecimal.ZERO, "kg"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("quantity");
  }

  @Test
  void duplicateProductEanWithinOneRecipeIsRejected() {
    RecipeIngredient sameProductOtherAmount =
        new RecipeIngredient("5411188117297", new BigDecimal("0.1"), "kg");

    assertThatThrownBy(
            () ->
                Recipe.createHousehold(
                    UUID.randomUUID(),
                    HH_A,
                    "Soep",
                    null,
                    2,
                    List.of(KIPFILET, sameProductOtherAmount),
                    Set.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("EAN");
  }

  @Test
  void ingredientWithoutUnitIsRejected() {
    assertThatThrownBy(() -> new RecipeIngredient("5411188117297", BigDecimal.ONE, " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unit");
  }

  // --- Tag-normalisatie ---

  @Test
  void tagsAreTrimmedUppercasedAndDeduped() {
    Recipe recipe =
        Recipe.createHousehold(
            UUID.randomUUID(),
            HH_A,
            "Soep",
            null,
            2,
            List.of(UIEN),
            Set.of(" kids ", "KIDS", "vegetarian", ""));

    assertThat(recipe.tags()).containsExactlyInAnyOrder("KIDS", "VEGETARIAN");
  }

  // --- Overgangen: submit/approve/reject (spec §4.2/§4.4) ---

  @Test
  void submitForReviewMovesHouseholdToPendingWithAudit() {
    Recipe submitted = handmatig(HH_A).submitForReview(USER);

    assertThat(submitted.scope()).isEqualTo(Scope.PENDING);
    assertThat(submitted.ownerHouseholdId()).isEqualTo(HH_A);
    assertThat(submitted.submittedByUserId()).isEqualTo(USER);
    assertThat(submitted.submittedAt()).isNotNull();
    // het origineel blijft ongewijzigd (immutable)
    assertThat(handmatig(HH_A).scope()).isEqualTo(Scope.HOUSEHOLD);
  }

  @Test
  void submitFromGlobalIsRejected() {
    assertThatThrownBy(() -> pastaCarbonara().submitForReview(USER))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("HOUSEHOLD");
  }

  @Test
  void approveMovesPendingToGlobalAndClearsOwnerButKeepsAudit() {
    Recipe submitted = handmatig(HH_A).submitForReview(USER);

    Recipe approved = submitted.approve();

    assertThat(approved.scope()).isEqualTo(Scope.GLOBAL);
    assertThat(approved.ownerHouseholdId()).isNull();
    assertThat(approved.submittedByUserId()).isEqualTo(USER);
    assertThat(approved.submittedAt()).isNotNull();
    assertThat(approved.rejectionReason()).isNull();
  }

  @Test
  void approveFromHouseholdIsRejected() {
    assertThatThrownBy(() -> handmatig(HH_A).approve())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("PENDING");
  }

  @Test
  void rejectMovesPendingBackToHouseholdWithReason() {
    Recipe submitted = handmatig(HH_A).submitForReview(USER);

    Recipe rejected = submitted.reject("Te weinig details");

    assertThat(rejected.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(rejected.ownerHouseholdId()).isEqualTo(HH_A);
    assertThat(rejected.rejectionReason()).isEqualTo("Te weinig details");
    assertThat(rejected.submittedByUserId()).isEqualTo(USER);
  }

  @Test
  void rejectFromGlobalIsRejected() {
    assertThatThrownBy(() -> pastaCarbonara().reject("om het zeggen"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("PENDING");
  }

  // --- Fork (spec §4.4) ---

  @Test
  void forkCopiesGlobalIntoHouseholdEntryWithOrigin() {
    Recipe global = pastaCarbonara();

    Recipe fork = Recipe.fork(UUID.randomUUID(), global, HH_A);

    assertThat(fork.id()).isNotEqualTo(global.id());
    assertThat(fork.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(fork.ownerHouseholdId()).isEqualTo(HH_A);
    assertThat(fork.forkedFromRecipeId()).isEqualTo(global.id());
    assertThat(fork.name()).isEqualTo(global.name());
    assertThat(fork.ingredients()).isEqualTo(global.ingredients());
    assertThat(fork.tags()).isEqualTo(global.tags());
    assertThat(fork.servings()).isEqualTo(global.servings());
  }

  @Test
  void forkKeepsAiProvenanceFlag() {
    // Een GLOBAL recept met aiGenerated=true kan alleen via restore (persistentie-pad):
    // createAiGenerated is per definitie HOUSEHOLD-scoped.
    Recipe globalAi =
        Recipe.restore(
            UUID.randomUUID(),
            "AI-pasta",
            null,
            2,
            true,
            Scope.GLOBAL,
            null,
            null,
            null,
            null,
            null,
            List.of(UIEN),
            Set.of());

    Recipe fork = Recipe.fork(UUID.randomUUID(), globalAi, HH_A);

    assertThat(fork.aiGenerated()).isTrue();
    assertThat(fork.scope()).isEqualTo(Scope.HOUSEHOLD);
  }

  @Test
  void forkFromNonGlobalIsRejected() {
    Recipe household = handmatig(HH_A);

    assertThatThrownBy(() -> Recipe.fork(UUID.randomUUID(), household, HH_B))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GLOBAL");
  }

  // --- Admin-update (PUT /admin/recipes/{id}, spec §4.2) ---

  @Test
  void updateChangesGlobalRecipeFields() {
    Recipe updated =
        pastaCarbonara()
            .update(
                "Pasta Carbonara Deluxe",
                "Met extra pancetta",
                4,
                List.of(UIEN),
                Set.of("italian"));

    assertThat(updated.name()).isEqualTo("Pasta Carbonara Deluxe");
    assertThat(updated.description()).isEqualTo("Met extra pancetta");
    assertThat(updated.servings()).isEqualTo(4);
    assertThat(updated.ingredients()).containsExactly(UIEN);
    assertThat(updated.tags()).containsExactly("ITALIAN");
    assertThat(updated.scope()).isEqualTo(Scope.GLOBAL);
  }

  @Test
  void updateOnNonGlobalIsRejected() {
    assertThatThrownBy(() -> handmatig(HH_A).update("Naam", null, 2, List.of(UIEN), Set.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GLOBAL");
  }

  @Test
  void updateWithInvalidNameIsRejected() {
    assertThatThrownBy(() -> pastaCarbonara().update("", null, 2, List.of(UIEN), Set.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
