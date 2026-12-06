package com.kitchensync.shoppinglist.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kitchensync.shoppinglist.application.ShoppingListDtos.AddItemRequest;
import com.kitchensync.shoppinglist.domain.ShoppingList;
import com.kitchensync.shoppinglist.domain.ShoppingListRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Shopping-list-use-cases tegen een in-memory repository + stub-clients: generate (menu − voorraad,
 * V13), handmatig item, afvinken + completie-detectie (V14-events), tenant-isolatie.
 */
class ShoppingListUseCasesTest {

  private InMemoryShoppingListRepository repository;
  private ShoppingListUseCases useCases;
  private final List<ListEvent> published = new ArrayList<>();
  private final Map<UUID, MenuClient.ActiveMenu> menus = new HashMap<>();
  private final Map<UUID, List<InventoryClient.StockItem>> stock = new HashMap<>();
  private final Map<UUID, List<String>> recipeEans = new HashMap<>();

  private final UUID household = UUID.randomUUID();
  private final UUID otherHousehold = UUID.randomUUID();

  @BeforeEach
  void setup() {
    repository = new InMemoryShoppingListRepository();
    published.clear();
    menus.clear();
    stock.clear();
    recipeEans.clear();
    MenuClient menuClient =
        new MenuClient() {
          @Override
          public ActiveMenu activeMenu(UUID householdId, LocalDate weekStart) {
            return menus.get(householdId);
          }
        };
    InventoryClient inventoryClient =
        new InventoryClient() {
          @Override
          public List<StockItem> stock(UUID householdId) {
            return stock.getOrDefault(householdId, List.of());
          }

          @Override
          public Map<String, String> productNames(List<String> eans, UUID householdId) {
            return Map.of();
          }
        };
    RecipeClient recipeClient =
        new RecipeClient() {
          @Override
          public List<String> ingredientEans(UUID recipeId, UUID householdId) {
            return recipeEans.getOrDefault(recipeId, List.of());
          }
        };
    ListEventPublisher publisher =
        new ListEventPublisher() {
          @Override
          public void publish(ListEvent event) {
            published.add(event);
          }

          @Override
          public Registration subscribe(
              UUID listId, java.util.function.Consumer<ListEvent> listener) {
            return () -> {};
          }
        };
    useCases =
        new ShoppingListUseCases(repository, menuClient, inventoryClient, recipeClient, publisher);
  }

  // --- Generate (V13: menu − voorraad; 409 zonder menu) ---

  @Test
  void generateWithoutMenuIs409() {
    assertThatThrownBy(() -> useCases.generate(household, null, null))
        .isInstanceOf(ShoppingListApiException.class)
        .extracting(ex -> ((ShoppingListApiException) ex).code())
        .isEqualTo(ShoppingListApiException.Code.NO_MENU);
  }

  @Test
  void generateSubtractsStockFromMenu() {
    UUID recipeId = UUID.randomUUID();
    menus.put(
        household,
        new MenuClient.ActiveMenu(UUID.randomUUID(), thisWeekStart(), List.of(recipeId)));
    recipeEans.put(recipeId, List.of("e-melk", "e-brood", "e-melk"));
    stock.put(
        household,
        List.of(new InventoryClient.StockItem(UUID.randomUUID(), "e-brood", "Brood", null)));

    var response = useCases.generate(household, null, null);

    // Melk (2× in het recept, distinct) ontbreekt → één item; brood is in voorraad → geen item.
    assertThat(response.items()).hasSize(1);
    assertThat(response.items().getFirst().productEan13()).isEqualTo("e-melk");
    assertThat(response.items().getFirst().source()).isEqualTo(ShoppingList.Source.MENU);
    assertThat(response.generatedFromMenuId()).isNotNull();
  }

  @Test
  void generateTwiceReturnsTheSameList() {
    UUID recipeId = UUID.randomUUID();
    menus.put(
        household,
        new MenuClient.ActiveMenu(UUID.randomUUID(), thisWeekStart(), List.of(recipeId)));
    recipeEans.put(recipeId, List.of("e-melk"));

    var first = useCases.generate(household, null, null);
    var second = useCases.generate(household, null, null);

    assertThat(second.id()).isEqualTo(first.id());
  }

  @Test
  void generateWithMustUseItemsAddsThemAsManualItems() {
    UUID recipeId = UUID.randomUUID();
    menus.put(
        household,
        new MenuClient.ActiveMenu(UUID.randomUUID(), thisWeekStart(), List.of(recipeId)));
    recipeEans.put(recipeId, List.of());
    UUID mustUse = UUID.randomUUID();

    var response = useCases.generate(household, null, List.of(mustUse));

    assertThat(response.items()).anyMatch(i -> i.name().contains(mustUse.toString()));
  }

  // --- Items: handmatig + afvinken + events (V14) ---

  @Test
  void addItemCreatesManualItemAndPublishesEvent() {
    UUID listId = seedActiveList();

    var response =
        useCases.addItem(
            household, listId, new AddItemRequest("Kaas", new BigDecimal("2"), "gram"));

    // De seeded lijst had al één item ("Melk"); de handmatige toevoeging is erbij.
    assertThat(response.items()).hasSize(2);
    assertThat(response.items())
        .anyMatch(i -> i.name().equals("Kaas") && i.source() == ShoppingList.Source.MANUAL);
    assertThat(published).extracting(ListEvent::type).contains(ListEvent.ITEM_ADDED);
  }

  @Test
  void updateItemChecksOffAndPublishesUpdatedEvent() {
    UUID listId = seedActiveList();
    UUID itemId = repository.findById(listId, household).orElseThrow().items().getFirst().id();

    useCases.updateItem(household, listId, itemId, true);

    var updated = repository.findById(listId, household).orElseThrow();
    assertThat(updated.items().getFirst().checkedOff()).isTrue();
    assertThat(published).extracting(ListEvent::type).contains(ListEvent.ITEM_UPDATED);
  }

  @Test
  void checkOffAllItemsMarksListCompletedAndPublishesEvent() {
    UUID listId = seedActiveList();
    UUID itemA = repository.findById(listId, household).orElseThrow().items().get(0).id();
    // Tweede item toevoegen en allebei afvinken.
    useCases.addItem(household, listId, new AddItemRequest("Brood", BigDecimal.ONE, null));
    UUID itemB = repository.findById(listId, household).orElseThrow().items().get(1).id();

    useCases.updateItem(household, listId, itemA, true);
    useCases.updateItem(household, listId, itemB, true);

    var completed = repository.findById(listId, household).orElseThrow();
    assertThat(completed.status()).isEqualTo(ShoppingList.Status.COMPLETED);
    assertThat(published).extracting(ListEvent::type).contains(ListEvent.LIST_COMPLETED);
  }

  @Test
  void addItemOnCompletedListIs422() {
    UUID listId = seedActiveList();
    UUID itemId = repository.findById(listId, household).orElseThrow().items().getFirst().id();
    useCases.updateItem(household, listId, itemId, true);

    assertThatThrownBy(
            () ->
                useCases.addItem(household, listId, new AddItemRequest("X", BigDecimal.ONE, null)))
        .isInstanceOf(ShoppingListApiException.class)
        .extracting(ex -> ((ShoppingListApiException) ex).status())
        .isEqualTo(422);
  }

  @Test
  void removeItemRemovesAndPublishesRemovedEvent() {
    UUID listId = seedActiveList();
    UUID itemId = repository.findById(listId, household).orElseThrow().items().getFirst().id();

    useCases.removeItem(household, listId, itemId);

    assertThat(repository.findById(listId, household).orElseThrow().items()).isEmpty();
    assertThat(published).extracting(ListEvent::type).contains(ListEvent.ITEM_REMOVED);
  }

  // --- Tenant-isolatie ---

  @Test
  void getForeignListIs404() {
    UUID listId = seedActiveList();
    assertThatThrownBy(() -> useCases.get(otherHousehold, listId))
        .isInstanceOf(ShoppingListApiException.class)
        .extracting(ex -> ((ShoppingListApiException) ex).status())
        .isEqualTo(404);
  }

  // --- Helpers ---

  private UUID seedActiveList() {
    UUID listId = UUID.randomUUID();
    ShoppingList list =
        new ShoppingList(
            listId,
            household,
            thisWeekStart(),
            ShoppingList.Status.ACTIVE,
            null,
            java.time.Instant.now(),
            List.of(
                new ShoppingList.ListItem(
                    UUID.randomUUID(),
                    listId,
                    "Melk",
                    BigDecimal.ONE,
                    null,
                    ShoppingList.Source.MANUAL,
                    null,
                    false,
                    null,
                    null)));
    repository.save(list);
    return listId;
  }

  private static LocalDate thisWeekStart() {
    return LocalDate.now().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
  }

  /** In-memory implementatie van het domein-port (tenant-scoped). */
  private static final class InMemoryShoppingListRepository implements ShoppingListRepository {
    private final Map<UUID, ShoppingList> byId = new HashMap<>();

    @Override
    public ShoppingList save(ShoppingList list) {
      byId.put(list.id(), list);
      return list;
    }

    @Override
    public Optional<ShoppingList> findById(UUID id, UUID householdId) {
      return Optional.ofNullable(byId.get(id)).filter(l -> l.householdId().equals(householdId));
    }

    @Override
    public Optional<ShoppingList> findByHouseholdAndWeekStart(
        UUID householdId, LocalDate weekStart) {
      return byId.values().stream()
          .filter(l -> l.householdId().equals(householdId) && l.weekStart().equals(weekStart))
          .findFirst();
    }

    @Override
    public void delete(UUID id, UUID householdId) {
      byId.remove(id);
    }
  }
}
