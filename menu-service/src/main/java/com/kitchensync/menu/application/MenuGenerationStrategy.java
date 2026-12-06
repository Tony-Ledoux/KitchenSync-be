package com.kitchensync.menu.application;

import java.util.List;
import java.util.UUID;

/**
 * Port voor weekmenu-selectie (spec §5.1): {@code RuleBasedMenuStrategy} is de deterministische
 * default, {@code LlmMenuStrategy} (adapter.out.clients) de optionele AI-aanvulling. De use-case
 * ({@code MenuUseCases}) is engine-agnostic en kiest op basis van {@code MENU_ENGINE} +
 * beschikbaarheid.
 */
public interface MenuGenerationStrategy {

  /**
   * Selecteer recepten voor de week. {@code context} bevat alle benodigde data (recepten,
   * profielen, voorraad, filters) — de strategie roept niets zelf aan.
   */
  List<DaySelection> select(GenerationContext context);

  /** Volledige context voor één generatie-run (immutable, door de use-case gebouwd). */
  record GenerationContext(
      List<RecipeClient.RecipeSummary> recipes,
      List<AuthClient.DietProfile> profiles,
      List<AuthClient.DietProfile> presentProfiles,
      List<InventoryClient.StockItem> stock,
      List<String> mustUseEans,
      List<UUID> recentlyUsedRecipeIds,
      AllergenLookup allergenLookup) {

    /** Allergeen-lookup per EAN (inventory-client; menu "kent" allergeen-data niet zelf). */
    @FunctionalInterface
    interface AllergenLookup {
      List<String> forEan(String ean);
    }
  }

  /** Selectie voor één dag: 1+ porties (dag 1 = maandag t/m 7 = zondag). */
  record DaySelection(int dayOfWeek, List<Day> days) {
    public DaySelection {
      days = List.copyOf(days);
    }

    /** Één portie: recept + porties + optionele notitie. */
    public record Day(UUID recipeId, int servings, String note) {}
  }
}
