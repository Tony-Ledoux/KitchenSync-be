package com.kitchensync.menu.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.menu.application.MenuGenerationStrategy.DaySelection;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Rule-based scoring (spec §5.2): hard filters (allergeen/dislike), voorraad-bonus, verbruik-eerst,
 * variatie-bonus, diversiteitsregel (max 1× per week).
 */
class RuleBasedMenuStrategyTest {

  private final RuleBasedMenuStrategy strategy = new RuleBasedMenuStrategy();

  private static RecipeClient.RecipeSummary recipe(String name, String... eans) {
    return new RecipeClient.RecipeSummary(UUID.randomUUID(), name, List.of(eans), List.of(), 2);
  }

  private static AuthClient.DietProfile profile(
      String kind,
      UUID id,
      List<String> allergens,
      List<String> preferences,
      List<String> dislikes) {
    return new AuthClient.DietProfile(kind, id, "Test", allergens, preferences, dislikes);
  }

  private static MenuGenerationStrategy.GenerationContext context(
      List<RecipeClient.RecipeSummary> recipes,
      List<AuthClient.DietProfile> present,
      List<InventoryClient.StockItem> stock) {
    return new MenuGenerationStrategy.GenerationContext(
        recipes, List.of(), present, stock, List.of(), List.of(), ean -> List.of());
  }

  /** Context met een echte allergeen-lookup (test: e-melk → melk). */
  private static MenuGenerationStrategy.GenerationContext contextWithAllergens(
      List<RecipeClient.RecipeSummary> recipes,
      List<AuthClient.DietProfile> present,
      MenuGenerationStrategy.GenerationContext.AllergenLookup allergenLookup) {
    return new MenuGenerationStrategy.GenerationContext(
        recipes, List.of(), present, List.of(), List.of(), List.of(), allergenLookup);
  }

  @Test
  void highestCoverageWinsWhenNoConstraints() {
    RecipeClient.RecipeSummary full = recipe("Volledig", "e1", "e2");
    RecipeClient.RecipeSummary half = recipe("Half", "e1", "e9");
    List<DaySelection> selection =
        strategy.select(
            context(
                List.of(full, half),
                List.of(),
                List.of(
                    new InventoryClient.StockItem(UUID.randomUUID(), "e1", "A", null),
                    new InventoryClient.StockItem(UUID.randomUUID(), "e2", "B", null))));
    assertThat(selection).isNotEmpty();
    assertThat(selection.stream().flatMap(d -> d.days().stream()).findFirst())
        .get()
        .extracting(DaySelection.Day::recipeId)
        .isEqualTo(full.id());
  }

  @Test
  void allergenOfPresentMemberHardFiltersRecipe() {
    // Vaste UUID's: de selectie-logica kan op score+naam vallen; deterministic asserts zijn
    // daardoor betrouwbaar.
    UUID melkrijstId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID broodId = UUID.fromString("00000000-0000-0000-0000-000000000002");
    UUID soepId = UUID.fromString("00000000-0000-0000-0000-000000000003");
    RecipeClient.RecipeSummary metMelk =
        new RecipeClient.RecipeSummary(melkrijstId, "Melkrijst", List.of("e-melk"), List.of(), 2);
    RecipeClient.RecipeSummary veilig1 =
        new RecipeClient.RecipeSummary(broodId, "Brood", List.of("e-brood"), List.of(), 2);
    RecipeClient.RecipeSummary veilig2 =
        new RecipeClient.RecipeSummary(soepId, "Soep", List.of("e-soep"), List.of(), 2);
    // Melkrijst valt af (hard filter −1000 via de allergeen-lookup); de twee veilige
    // recepten vullen de week.
    List<DaySelection> selection =
        strategy.select(
            contextWithAllergens(
                List.of(metMelk, veilig1, veilig2),
                List.of(
                    profile("MEMBER", UUID.randomUUID(), List.of("melk"), List.of(), List.of())),
                ean -> "e-melk".equals(ean) ? List.of("melk") : List.of()));
    List<UUID> used =
        selection.stream().flatMap(d -> d.days().stream()).map(DaySelection.Day::recipeId).toList();
    assertThat(used).doesNotContain(melkrijstId);
    assertThat(used).containsExactlyInAnyOrder(broodId, soepId);
  }

  @Test
  void dislikedTagHardFiltersRecipe() {
    RecipeClient.RecipeSummary metDislike =
        new RecipeClient.RecipeSummary(
            UUID.randomUUID(), "Bladerdeeg", List.of("e1"), List.of("BLADERDEEG"), 2);
    RecipeClient.RecipeSummary veilig = recipe("Soep", "e2");
    List<DaySelection> selection =
        strategy.select(
            context(
                List.of(metDislike, veilig),
                List.of(
                    profile(
                        "MEMBER", UUID.randomUUID(), List.of(), List.of(), List.of("bladerdeeg"))),
                List.of()));
    assertThat(selection.stream().flatMap(d -> d.days().stream()).findFirst())
        .get()
        .extracting(DaySelection.Day::recipeId)
        .isEqualTo(veilig.id());
  }

  @Test
  void varietyBonusPrefersUnseenRecipe() {
    UUID seenId = UUID.randomUUID();
    RecipeClient.RecipeSummary gezien =
        new RecipeClient.RecipeSummary(seenId, "Gezien", List.of("e1"), List.of(), 2);
    RecipeClient.RecipeSummary ongezien =
        new RecipeClient.RecipeSummary(UUID.randomUUID(), "Ongezien", List.of("e1"), List.of(), 2);
    List<DaySelection> selection =
        strategy.select(
            new MenuGenerationStrategy.GenerationContext(
                List.of(gezien, ongezien),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(seenId), // dit recept werd deze maand al gebruikt
                ean -> List.of()));
    assertThat(selection.stream().flatMap(d -> d.days().stream()).findFirst())
        .get()
        .extracting(DaySelection.Day::recipeId)
        .isEqualTo(ongezien.id());
  }

  @Test
  void diversityRuleLimitsOneUsePerWeek() {
    // Twee identieke recepten (zelfde naam, andere id's): alleen het EEN mag in de week.
    RecipeClient.RecipeSummary a = recipe("A", "e1");
    RecipeClient.RecipeSummary b = recipe("B", "e1");
    List<DaySelection> selection = strategy.select(context(List.of(a, b), List.of(), List.of()));
    List<UUID> used =
        selection.stream().flatMap(d -> d.days().stream()).map(DaySelection.Day::recipeId).toList();
    assertThat(used).doesNotHaveDuplicates();
  }

  @Test
  void emptyCatalogYieldsEmptySelection() {
    assertThat(strategy.select(context(List.of(), List.of(), List.of()))).isEmpty();
  }

  @Test
  void expiringStockGetsUseFirstBonus() {
    // Eén voorraad-item dat over 2 dagen vervalt + een neutraal item: het recept dat het
    // vervallende item gebruikt krijgt +40 (verbruik-eerst) en wint van een recept zonder.
    RecipeClient.RecipeSummary metVervaldatum = recipe("Yoghurtpannenkoeken", "e-vervalt");
    RecipeClient.RecipeSummary neutraal = recipe("Brood", "e-brood");
    List<DaySelection> selection =
        strategy.select(
            context(
                List.of(metVervaldatum, neutraal),
                List.of(),
                List.of(
                    new InventoryClient.StockItem(
                        UUID.randomUUID(),
                        "e-vervalt",
                        "Yoghurt",
                        LocalDate.now().plus(2, ChronoUnit.DAYS)))));
    assertThat(selection).isNotEmpty();
    assertThat(selection.stream().flatMap(d -> d.days().stream()).findFirst())
        .get()
        .extracting(DaySelection.Day::recipeId)
        .isEqualTo(metVervaldatum.id());
  }
}
