package com.kitchensync.menu.application;

import com.kitchensync.menu.application.MenuDtos.GeneratedMenu;
import com.kitchensync.menu.application.MenuGenerationStrategy.DaySelection;
import com.kitchensync.menu.domain.Menu;
import com.kitchensync.menu.domain.MenuRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Weekmenu-use-case (spec §4.5 + §5.1/§5.2): {@code POST /api/menus/generate} — engine-agnostic
 * selectie via {@link MenuGenerationStrategy} (rules default; LLM optioneel met rules-fallback),
 * opslaan als nieuw menu, renderen met receptdetails. {@code GET /api/menus/next-week} levert het
 * actieve menu met details.
 *
 * <p>Tenant-isolatie: alle queries op householdId (de gateway-headers zijn een gevalideerd feit —
 * fase 5 JWT-trust, §10).
 */
@Service
public class MenuUseCases {

  private final MenuRepository menus;
  private final RecipeClient recipes;
  private final AuthClient auth;
  private final InventoryClient inventory;
  private final RuleBasedMenuStrategy ruleBased;
  private final LlmClient llm;
  private final String engine;

  /** Optioneel: LLM-menu-strategie (aait met LLM_API_KEY; afwezig → rules-fallback, §5.1). */
  private final MenuGenerationStrategy llmStrategy;

  public MenuUseCases(
      MenuRepository menus,
      RecipeClient recipes,
      AuthClient auth,
      InventoryClient inventory,
      RuleBasedMenuStrategy ruleBased,
      LlmClient llm,
      @org.springframework.lang.Nullable MenuGenerationStrategy llmStrategy,
      @org.springframework.beans.factory.annotation.Value("${menu.engine:auto}") String engine) {
    this.menus = menus;
    this.recipes = recipes;
    this.auth = auth;
    this.inventory = inventory;
    this.ruleBased = ruleBased;
    this.llm = llm;
    this.llmStrategy = llmStrategy;
    this.engine = engine;
  }

  /**
   * Genereer het weekmenu voor {@code request}: selectie via de gekozen engine (auto → LLM met
   * rules-fallback, §5.1), opslaan als nieuw menu voor deze week (vervangt een bestaand menu van
   * dezelfde week — uniek index), renderen met receptdetails.
   */
  @Transactional
  public GeneratedMenu generate(UUID householdId, GenerateMenuRequest request) {
    LocalDate weekStart = request.effectiveWeekStart();
    List<RecipeClient.RecipeSummary> candidates = recipes.effectiveRecipes(householdId);
    if (candidates.isEmpty()) {
      throw new MenuApiException(
          "Geen recepten beschikbaar om een weekmenu van te genereren",
          MenuApiException.Code.NOT_FOUND,
          404);
    }

    List<AuthClient.DietProfile> profiles = auth.dietProfiles(householdId);
    List<UUID> presentIds = new ArrayList<>();
    if (request.presentMemberIds() != null) {
      presentIds.addAll(request.presentMemberIds());
    }
    if (request.presentDependentIds() != null) {
      presentIds.addAll(request.presentDependentIds());
    }
    List<AuthClient.DietProfile> presentProfiles =
        profiles.stream().filter(p -> presentIds.contains(p.id())).toList();

    // mustUseItemIds zijn inventory-item-ids → EAN's via de voorraad-snapshot (match op item-id).
    List<InventoryClient.StockItem> stock = inventory.stock(householdId);
    List<String> mustUseEans =
        request.mustUseItemIds() == null || request.mustUseItemIds().isEmpty()
            ? List.of()
            : stock.stream()
                .filter(s -> s.id() != null && request.mustUseItemIds().contains(s.id()))
                .map(InventoryClient.StockItem::ean13)
                .toList();

    List<String> eans =
        candidates.stream().flatMap(r -> r.ingredientEans().stream()).distinct().toList();
    Map<String, List<String>> allergenMap = inventory.allergensForEans(eans, householdId);

    MenuGenerationStrategy.GenerationContext context =
        new MenuGenerationStrategy.GenerationContext(
            candidates,
            profiles,
            presentProfiles,
            stock,
            mustUseEans,
            menus.recipeIdsUsedThisMonth(householdId),
            ean -> allergenMap.getOrDefault(ean, List.of()));

    Menu.Engine usedEngine = Menu.Engine.RULES;
    List<DaySelection> selection;
    String requested = request.effectiveEngine();
    if ("llm".equals(requested) || "auto".equals(requested)) {
      try {
        selection = llmStrategy().select(context);
        usedEngine = Menu.Engine.LLM;
      } catch (LlmClient.LlmUnavailableException e) {
        // §5.1 auto: LLM fout/timeout/geen sleutel → rules-fallback, naadloos.
        if ("llm".equals(requested)) {
          throw new MenuApiException(
              "LLM-engine niet beschikbaar en 'llm' is expliciet gevraagd",
              MenuApiException.Code.UNPROCESSABLE,
              422);
        }
        selection = ruleBased.select(context);
      }
    } else {
      selection = ruleBased.select(context);
    }
    if (selection.isEmpty()) {
      throw new MenuApiException(
          "Geen recepten die aan de filter/preferenties voldoen",
          MenuApiException.Code.NOT_FOUND,
          404);
    }

    // Opslaan: bestaand menu van dezelfde week vervangen (uniek index household+week).
    menus
        .findByHouseholdAndWeekStart(householdId, weekStart)
        .ifPresent(existing -> menus.delete(existing.id(), householdId));
    Menu menu =
        new Menu(
            UUID.randomUUID(),
            householdId,
            weekStart,
            usedEngine,
            Instant.now(),
            new ArrayList<>());
    List<Menu.MenuItem> items = new ArrayList<>();
    for (DaySelection day : selection) {
      for (DaySelection.Day portie : day.days()) {
        items.add(
            new Menu.MenuItem(
                UUID.randomUUID(),
                menu.id(),
                day.dayOfWeek(),
                portie.recipeId(),
                portie.servings(),
                portie.note()));
      }
    }
    menu =
        new Menu(
            menu.id(),
            menu.householdId(),
            menu.weekStart(),
            menu.engine(),
            menu.createdAt(),
            items);
    Menu saved = menus.save(menu);
    return render(householdId, saved, candidates);
  }

  /** Actief menu van komende/actuele week met receptdetails (spec §4.5 next-week). */
  @Transactional(readOnly = true)
  public GeneratedMenu nextWeek(UUID householdId) {
    LocalDate weekStart =
        LocalDate.now()
            .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
    Menu menu = menus.findByHouseholdAndWeekStart(householdId, weekStart).orElse(null);
    if (menu == null) {
      throw new MenuApiException(
          "Geen weekmenu voor deze week", MenuApiException.Code.NOT_FOUND, 404);
    }
    List<RecipeClient.RecipeSummary> candidates = recipes.effectiveRecipes(householdId);
    return render(householdId, menu, candidates);
  }

  /**
   * Het actieve menu voor {@code weekStart} (interne route, V17: shopping-list-generatie). {@code
   * Optional.empty()} als er geen is — de caller (InternalMenuController) mapt dit naar null/404.
   */
  @Transactional(readOnly = true)
  public java.util.Optional<Menu> activeMenu(UUID householdId, LocalDate weekStart) {
    return menus.findByHouseholdAndWeekStart(householdId, weekStart);
  }

  /** Dag/porties wijzigen (spec §4.5 PATCH item). */
  @Transactional
  public GeneratedMenu updateItem(
      UUID householdId, UUID menuId, UUID itemId, Integer dayOfWeek, Integer servings) {
    Menu menu =
        menus
            .findById(menuId, householdId)
            .orElseThrow(
                () ->
                    new MenuApiException(
                        "Menu niet gevonden", MenuApiException.Code.NOT_FOUND, 404));
    List<Menu.MenuItem> items = new ArrayList<>(menu.items());
    boolean found = false;
    for (int i = 0; i < items.size(); i++) {
      Menu.MenuItem item = items.get(i);
      if (item.id().equals(itemId)) {
        found = true;
        int newDay = dayOfWeek != null ? dayOfWeek : item.dayOfWeek();
        int newServings = servings != null ? servings : item.servings();
        items.set(
            i,
            new Menu.MenuItem(
                item.id(), item.menuId(), newDay, item.recipeId(), newServings, item.note()));
      }
    }
    if (!found) {
      throw new MenuApiException(
          "Item niet gevonden in dit menu", MenuApiException.Code.NOT_FOUND, 404);
    }
    Menu updated =
        new Menu(
            menu.id(),
            menu.householdId(),
            menu.weekStart(),
            menu.engine(),
            menu.createdAt(),
            items);
    Menu saved = menus.save(updated);
    return render(householdId, saved, recipes.effectiveRecipes(householdId));
  }

  /** Item verwijderen (spec §4.5 DELETE item). */
  @Transactional
  public GeneratedMenu removeItem(UUID householdId, UUID menuId, UUID itemId) {
    Menu menu =
        menus
            .findById(menuId, householdId)
            .orElseThrow(
                () ->
                    new MenuApiException(
                        "Menu niet gevonden", MenuApiException.Code.NOT_FOUND, 404));
    List<Menu.MenuItem> items = menu.items().stream().filter(i -> !i.id().equals(itemId)).toList();
    if (items.size() == menu.items().size()) {
      throw new MenuApiException(
          "Item niet gevonden in dit menu", MenuApiException.Code.NOT_FOUND, 404);
    }
    Menu updated =
        new Menu(
            menu.id(),
            menu.householdId(),
            menu.weekStart(),
            menu.engine(),
            menu.createdAt(),
            items);
    Menu saved = menus.save(updated);
    return render(householdId, saved, recipes.effectiveRecipes(householdId));
  }

  // --- Helpers ---

  /**
   * LLM-strategie: een optionele bean (adapter.out.clients, actief met {@code LLM_API_KEY}).
   * Afwezig → {@link LlmClient.LlmUnavailableException} → rules-fallback (§5.1, nooit faalbaar).
   */
  private MenuGenerationStrategy llmStrategy() {
    if (llmStrategy == null) {
      throw new LlmClient.LlmUnavailableException("Geen LLM-strategie geconfigureerd", null);
    }
    return llmStrategy;
  }

  /**
   * Render: menu + items + receptdetails (ontbrekende recepten overgeslagen, migration-commentaar).
   */
  private GeneratedMenu render(
      UUID householdId, Menu menu, List<RecipeClient.RecipeSummary> candidates) {
    Map<UUID, RecipeClient.RecipeSummary> byId =
        candidates.stream()
            .collect(Collectors.toMap(RecipeClient.RecipeSummary::id, Function.identity()));
    List<MenuDtos.MenuItemResponse> itemDtos =
        menu.items().stream()
            .map(
                item -> {
                  RecipeClient.RecipeSummary recipe = byId.get(item.recipeId());
                  return new MenuDtos.MenuItemResponse(
                      item.id(),
                      item.dayOfWeek(),
                      item.recipeId(),
                      recipe == null ? null : recipe.name(),
                      item.servings(),
                      item.note());
                })
            .toList();
    return new GeneratedMenu(
        menu.id(), householdId, menu.weekStart(), menu.engine(), menu.createdAt(), itemDtos);
  }
}
