package com.kitchensync.recipe.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import com.kitchensync.recipe.domain.Scope;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integratietest voor recept-persistentie op echte MySQL (Testcontainers, slice 4b). Bewijst:
 * roundtrip (incl. ingredienten + tags), tenant-isolatie van de effectieve-catalogus-query
 * (negative cases — AGENTS-handoff fase 3, les 13), tag-/scope-filters, submit-queue en
 * paginatie. @Transactional rollback werkt hier wél (JPA, anders dan de Mongo-setup).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class RecipeRepositoryAdapterTest {

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
  }

  @Autowired private RecipeRepository recipes;

  private static final UUID HH_A = UUID.randomUUID();
  private static final UUID HH_B = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();

  private static final RecipeIngredient KIPFILET =
      new RecipeIngredient("5411188117297", new BigDecimal("0.300"), "kg");
  private static final RecipeIngredient UIEN =
      new RecipeIngredient("8712345678906", new BigDecimal("2"), "stk");

  private Recipe householdRecipe(UUID householdId, String name, Set<String> tags) {
    return Recipe.createHousehold(
        UUID.randomUUID(), householdId, name, null, 2, List.of(KIPFILET, UIEN), tags);
  }

  // --- Roundtrip ---

  @Test
  void recipeRoundTripsWithIngredientsAndTags() {
    Recipe saved = recipes.save(householdRecipe(HH_A, "Kip met ui en room", Set.of("kids")));

    Recipe loaded = recipes.findById(saved.id()).orElseThrow();

    assertThat(loaded.name()).isEqualTo("Kip met ui en room");
    assertThat(loaded.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(loaded.ownerHouseholdId()).isEqualTo(HH_A);
    assertThat(loaded.servings()).isEqualTo(2);
    assertThat(loaded.tags()).containsExactly("KIDS"); // genormaliseerd door het domein
    // Set-semantiek: volgorde niet gegarandeerd (entity gebruikt Set). DECIMAL(10,3) geeft
    // BigDecimal met scale 3 terug → vergelijken opcompareTo, niet equals (schaal-arm).
    assertThat(loaded.ingredients())
        .extracting(RecipeIngredient::productEan13, RecipeIngredient::unit)
        .containsExactlyInAnyOrder(
            Tuple.tuple("5411188117297", "kg"), Tuple.tuple("8712345678906", "stk"));
    assertThat(loaded.ingredients())
        .filteredOn(i -> i.productEan13().equals("5411188117297"))
        .singleElement()
        .satisfies(i -> assertThat(i.quantity()).isEqualByComparingTo("0.3"));
  }

  @Test
  void scopeTransitionsPersistAcrossSaves() {
    Recipe submitted = recipes.save(householdRecipe(HH_A, "Soep", Set.of()).submitForReview(USER));
    assertThat(recipes.findById(submitted.id()).orElseThrow().scope()).isEqualTo(Scope.PENDING);

    Recipe approved = recipes.save(submitted.approve());

    Recipe loaded = recipes.findById(approved.id()).orElseThrow();
    assertThat(loaded.scope()).isEqualTo(Scope.GLOBAL);
    assertThat(loaded.ownerHouseholdId()).isNull();
    assertThat(loaded.submittedByUserId()).isEqualTo(USER);
  }

  // --- Effectieve catalogus: tenant-isolatie (met NEGATIVE cases) ---

  @Test
  void effectiveCatalogueContainsGlobalAndOwnHouseholdEntries() {
    recipes.save(householdRecipe(HH_A, "Eigen soep", Set.of()));
    Recipe global =
        recipes.save(
            Recipe.createGlobal(
                UUID.randomUUID(), "Pasta Carbonara", null, 2, List.of(UIEN), Set.of("quick")));

    List<Recipe> forA = recipes.findEffective(HH_A, null, null, 0, 50);

    assertThat(forA).extracting(Recipe::name).contains("Eigen soep", "Pasta Carbonara");
  }

  @Test
  void effectiveCatalogueExcludesOtherHouseholdsEntries() {
    recipes.save(householdRecipe(HH_B, "Anders huishouden soep", Set.of()));

    assertThat(recipes.findEffective(HH_A, null, null, 0, 50))
        .extracting(Recipe::name)
        .doesNotContain("Anders huishouden soep");
    assertThat(recipes.countEffective(HH_A, null, null)).isZero();
  }

  @Test
  void pendingRecipeOfOtherHouseholdIsNotVisible() {
    recipes.save(householdRecipe(HH_B, "B-charmant", Set.of()).submitForReview(USER));

    assertThat(recipes.findEffective(HH_A, null, null, 0, 50))
        .extracting(Recipe::name)
        .doesNotContain("B-charmant");
  }

  // --- Filters (spec §4.4: tag + scope) ---

  @Test
  void tagFilterMatchesOnlyTaggedRecipes() {
    recipes.save(householdRecipe(HH_A, "Kids-pasta", Set.of("KIDS")));
    recipes.save(householdRecipe(HH_A, "Snelle soep", Set.of("QUICK")));

    List<Recipe> kids = recipes.findEffective(HH_A, "KIDS", null, 0, 50);

    assertThat(kids).extracting(Recipe::name).containsExactly("Kids-pasta");
    assertThat(recipes.countEffective(HH_A, "QUICK", null)).isEqualTo(1);
  }

  @Test
  void scopeFilterNarrowsToOwnScopeOnly() {
    recipes.save(householdRecipe(HH_A, "Eigen soep", Set.of()));
    recipes.save(
        Recipe.createGlobal(UUID.randomUUID(), "Global pastaa", null, 2, List.of(UIEN), Set.of()));

    List<Recipe> own = recipes.findEffective(HH_A, null, Scope.HOUSEHOLD, 0, 50);

    assertThat(own).extracting(Recipe::name).containsExactly("Eigen soep");
  }

  // --- Submit-queue + paginatie ---

  @Test
  void findPendingReturnsOnlyPendingRecipes() {
    recipes.save(householdRecipe(HH_A, "In diens", Set.of()).submitForReview(USER));
    recipes.save(householdRecipe(HH_A, "Gewoon", Set.of()));
    Recipe approved =
        recipes.save(
            householdRecipe(HH_B, "Goedgekeurd", Set.of()).submitForReview(USER).approve());
    recipes.save(approved);

    assertThat(recipes.findPending()).extracting(Recipe::name).containsExactly("In diens");
  }

  @Test
  void paginationSlicesTheEffectiveCatalogue() {
    for (int i = 0; i < 5; i++) {
      recipes.save(householdRecipe(HH_A, "Soep " + i, Set.of()));
    }

    List<Recipe> page0 = recipes.findEffective(HH_A, null, null, 0, 2);
    List<Recipe> page2 = recipes.findEffective(HH_A, null, null, 2, 2);

    assertThat(page0).hasSize(2);
    assertThat(page2).hasSize(1);
    assertThat(recipes.countEffective(HH_A, null, null)).isEqualTo(5);
  }
}
