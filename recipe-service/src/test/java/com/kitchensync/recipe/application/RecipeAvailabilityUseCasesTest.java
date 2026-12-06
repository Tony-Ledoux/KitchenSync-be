package com.kitchensync.recipe.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kitchensync.recipe.application.AvailabilityDtos.AvailablePage;
import com.kitchensync.recipe.domain.RatingRepository;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Slice 4f — available-scoring (spec §4.4 + defaults V2/V3): coverage-ranking, missingOnly en het
 * allergeen-filter. Pure unit-tests met gemockte repositories/client (geen Spring-context).
 */
class RecipeAvailabilityUseCasesTest {

  private static final UUID HH = UUID.randomUUID();

  private RecipeRepository recipes;
  private RatingRepository ratings;
  private InventoryClient inventory;
  private RecipeAvailabilityUseCases useCases;

  @BeforeEach
  void setup() {
    recipes = mock(RecipeRepository.class);
    ratings = mock(RatingRepository.class);
    inventory = mock(InventoryClient.class);
    when(ratings.findSummaryByRecipeId(any())).thenReturn(Optional.empty());
    useCases = new RecipeAvailabilityUseCases(recipes, ratings, inventory);
  }

  private Recipe recipe(String name, String... eans) {
    return Recipe.createHousehold(
        UUID.randomUUID(),
        HH,
        name,
        null,
        2,
        java.util.Arrays.stream(eans)
            .map(ean -> new RecipeIngredient(ean13(ean), BigDecimal.ONE, "stuks"))
            .toList(),
        Set.of());
  }

  /** Test-EAN's hoeven geen echte checkdigit te zijn — alleen het 13-cijfers-formaat telt. */
  private static String ean13(String digits) {
    return ("87123456789" + digits).substring(0, 13);
  }

  @Test
  void coverageRanksFullyStockedFirst() {
    Recipe complete = recipe("Pannenkoeken", "01", "02");
    Recipe partial = recipe("Bolognese", "01", "03");
    when(recipes.findEffective(HH, null, null, 0, 500)).thenReturn(List.of(partial, complete));
    when(inventory.stockedEans(HH)).thenReturn(List.of(ean13("01"), ean13("02")));

    AvailablePage page = useCases.available(HH, false, Set.of());

    assertThat(page.recipes()).hasSize(2);
    assertThat(page.recipes().getFirst().recipe().name()).isEqualTo("Pannenkoeken");
    assertThat(page.recipes().getFirst().coverage()).isEqualTo(1.0);
    assertThat(page.recipes().getLast().coverage()).isEqualTo(0.5);
    assertThat(page.total()).isEqualTo(2);
  }

  @Test
  void missingOnlyFiltersIncompleteRecipes() {
    Recipe complete = recipe("Pannenkoeken", "01", "02");
    Recipe partial = recipe("Bolognese", "01", "03");
    when(recipes.findEffective(HH, null, null, 0, 500)).thenReturn(List.of(complete, partial));
    when(inventory.stockedEans(HH)).thenReturn(List.of(ean13("01"), ean13("02")));

    AvailablePage page = useCases.available(HH, true, Set.of());

    assertThat(page.recipes()).hasSize(1);
    assertThat(page.recipes().getFirst().recipe().name()).isEqualTo("Pannenkoeken");
    assertThat(page.recipes().getFirst().missing()).isEmpty();
  }

  @Test
  void matchedAndMissingListsArePopulated() {
    Recipe recipe = recipe("Roerbak", "01", "02", "03");
    when(recipes.findEffective(HH, null, null, 0, 500)).thenReturn(List.of(recipe));
    when(inventory.stockedEans(HH)).thenReturn(List.of(ean13("01"), ean13("02")));

    var first = useCases.available(HH, false, Set.of()).recipes().getFirst();

    assertThat(first.matched()).containsExactly(ean13("01"), ean13("02"));
    assertThat(first.missing()).containsExactly(ean13("03"));
    assertThat(first.coverage()).isEqualTo(2.0 / 3.0);
  }

  @Test
  void allergenFilterRemovesRecipesWithAvoidedAllergen() {
    Recipe metNoten = recipe("Notengranola", "01");
    Recipe zonder = recipe("Havermout", "02");
    when(recipes.findEffective(HH, null, null, 0, 500)).thenReturn(List.of(metNoten, zonder));
    when(inventory.stockedEans(HH)).thenReturn(List.of(ean13("01"), ean13("02")));
    when(inventory.allergensForEans(anyList(), eq(HH)))
        .thenReturn(java.util.Map.of(ean13("01"), List.of("noten")));

    AvailablePage page = useCases.available(HH, false, Set.of("noten"));

    assertThat(page.recipes()).hasSize(1);
    assertThat(page.recipes().getFirst().recipe().name()).isEqualTo("Havermout");
  }

  @Test
  void allergensAreOnlyLookedUpWhenAvoidSetIsNonEmpty() {
    Recipe recipe = recipe("Pannenkoeken", "01");
    when(recipes.findEffective(HH, null, null, 0, 500)).thenReturn(List.of(recipe));
    when(inventory.stockedEans(HH)).thenReturn(List.of(ean13("01")));

    useCases.available(HH, false, Set.of());

    org.mockito.Mockito.verify(inventory, org.mockito.Mockito.never())
        .allergensForEans(anyList(), any());
  }

  @Test
  void emptyCatalogueIsEmptyPage() {
    when(recipes.findEffective(HH, null, null, 0, 500)).thenReturn(List.of());

    AvailablePage page = useCases.available(HH, false, Set.of());

    assertThat(page.recipes()).isEmpty();
    assertThat(page.total()).isZero();
  }
}
