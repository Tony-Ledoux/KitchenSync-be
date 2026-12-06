package com.kitchensync.shoppinglist.application;

import com.kitchensync.shoppinglist.application.ShoppingListDtos.AddItemRequest;
import com.kitchensync.shoppinglist.application.ShoppingListDtos.ListItemResponse;
import com.kitchensync.shoppinglist.application.ShoppingListDtos.ShoppingListResponse;
import com.kitchensync.shoppinglist.domain.ShoppingList;
import com.kitchensync.shoppinglist.domain.ShoppingList.Source;
import com.kitchensync.shoppinglist.domain.ShoppingListRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shopping-list-use-cases (fase 5, spec §4.6): generate uit het actieve weekmenu − voorraad
 * (default V13: geen menu → 409 {@code no-menu-for-week}), handmatig item, afvinken + verwijder
 * (SSE-broadcast, V14) en completie-detectie (alle items afgevinkt → status COMPLETED + {@code
 * LIST_COMPLETED}-event).
 *
 * <p>Tenant-isolatie: alle queries op householdId (gateway-headers zijn een gevalideerd feit).
 */
@Service
public class ShoppingListUseCases {

  private final ShoppingListRepository lists;
  private final MenuClient menus;
  private final InventoryClient inventory;
  private final RecipeClient recipes;
  private final ListEventPublisher events;

  public ShoppingListUseCases(
      ShoppingListRepository lists,
      MenuClient menus,
      InventoryClient inventory,
      RecipeClient recipes,
      ListEventPublisher events) {
    this.lists = lists;
    this.menus = menus;
    this.inventory = inventory;
    this.recipes = recipes;
    this.events = events;
  }

  /**
   * POST /api/shopping-lists/generate: actieve lijst van deze week ophalen of nieuw genereren uit
   * het menu dit weekeinde − voorraad. {@code weekStart} is optioneel (default: maandag van deze
   * week); {@code mustUseItems} komen als extra items op de lijst (V13).
   */
  @Transactional
  public ShoppingListResponse generate(
      UUID householdId, LocalDate weekStart, List<UUID> mustUseItems) {
    LocalDate effectiveWeek = weekStart != null ? weekStart : thisWeekStart();
    return lists
        .findByHouseholdAndWeekStart(householdId, effectiveWeek)
        .map(this::toResponse)
        .orElseGet(() -> generateNew(householdId, effectiveWeek, mustUseItems));
  }

  private ShoppingListResponse generateNew(
      UUID householdId, LocalDate weekStart, List<UUID> mustUseItems) {
    MenuClient.ActiveMenu menu = menus.activeMenu(householdId, weekStart);
    if (menu == null) {
      // Default V13: geen menu voor deze week → 409 (client kan eerst een menu genereren).
      throw new ShoppingListApiException(
          "Geen weekmenu voor deze week — genereer eerst een menu",
          ShoppingListApiException.Code.NO_MENU,
          409);
    }

    // Menu − voorraad: per recipe-EAN die niet in voorraad is, één item (bron MENU).
    List<String> missingEans = missingEansForMenu(householdId, menu.recipeIds());
    List<ShoppingList.ListItem> items = new ArrayList<>();
    Map<String, String> names = inventory.productNames(missingEans, householdId);
    for (String ean : missingEans) {
      items.add(
          new ShoppingList.ListItem(
              UUID.randomUUID(),
              null,
              names.getOrDefault(ean, ean),
              BigDecimal.ONE,
              null,
              Source.MENU,
              ean,
              false,
              null,
              null));
    }
    // mustUseItems (V13): extra items op de lijst (handmatige bron — de app kent ze niet
    // dieper; naam/eenheid komen later uit een inventory-uitbreiding).
    if (mustUseItems != null) {
      for (UUID itemId : mustUseItems) {
        items.add(
            new ShoppingList.ListItem(
                UUID.randomUUID(),
                null,
                "Verbruik eerst: " + itemId,
                BigDecimal.ONE,
                null,
                Source.MANUAL,
                null,
                false,
                null,
                null));
      }
    }

    UUID listId = UUID.randomUUID();
    ShoppingList list =
        new ShoppingList(
            listId,
            householdId,
            weekStart,
            ShoppingList.Status.ACTIVE,
            menu.menuId(),
            Instant.now(),
            items.stream().map(item -> withListId(item, listId)).toList());
    ShoppingList saved = lists.save(list);
    for (ShoppingList.ListItem item : saved.items()) {
      events.publish(ListEvent.itemAdded(saved.id(), toItemResponse(item)));
    }
    return toResponse(saved);
  }

  /** GET /api/shopping-lists/{id}. */
  @Transactional(readOnly = true)
  public ShoppingListResponse get(UUID householdId, UUID listId) {
    return lists
        .findById(listId, householdId)
        .map(this::toResponse)
        .orElseThrow(
            () ->
                new ShoppingListApiException(
                    "Lijst niet gevonden", ShoppingListApiException.Code.NOT_FOUND, 404));
  }

  /** POST /api/shopping-lists/{id}/items: handmatig item (SSE ITEM_ADDED). */
  @Transactional
  public ShoppingListResponse addItem(UUID householdId, UUID listId, AddItemRequest request) {
    ShoppingList list = requireList(householdId, listId);
    if (list.status() == ShoppingList.Status.COMPLETED) {
      throw new ShoppingListApiException(
          "Een afgeronde lijst accepts geen nieuwe items",
          ShoppingListApiException.Code.UNPROCESSABLE,
          422);
    }
    ShoppingList.ListItem item =
        new ShoppingList.ListItem(
            UUID.randomUUID(),
            listId,
            request.name(),
            request.quantity() == null ? BigDecimal.ONE : request.quantity(),
            request.unit(),
            Source.MANUAL,
            null,
            false,
            null,
            null);
    List<ShoppingList.ListItem> items = new ArrayList<>(list.items());
    items.add(item);
    ShoppingList updated = withItems(list, items);
    ShoppingList saved = lists.save(updated);
    events.publish(ListEvent.itemAdded(listId, toItemResponse(item)));
    return toResponse(saved);
  }

  /**
   * PATCH /api/shopping-lists/{id}/items/{itemId}: afvinken (SSE ITEM_UPDATED + eventueel
   * COMPLETED).
   */
  @Transactional
  public ShoppingListResponse updateItem(
      UUID householdId, UUID listId, UUID itemId, Boolean checkedOff) {
    ShoppingList list = requireList(householdId, listId);
    List<ShoppingList.ListItem> items = new ArrayList<>(list.items());
    boolean found = false;
    for (int i = 0; i < items.size(); i++) {
      ShoppingList.ListItem item = items.get(i);
      if (item.id().equals(itemId)) {
        found = true;
        UUID userId = null; // afvinker: de gateway headers dragen de user-id; best-effort hier
        items.set(
            i,
            Boolean.TRUE.equals(checkedOff)
                ? item.checkedOffBy(userId, Instant.now())
                : item.unchecked());
      }
    }
    if (!found) {
      throw new ShoppingListApiException(
          "Item niet gevonden", ShoppingListApiException.Code.NOT_FOUND, 404);
    }
    ShoppingList updated = withItems(list, items);
    ShoppingList saved = lists.save(updated);
    events.publish(
        ListEvent.itemUpdated(
            listId,
            saved.items().stream()
                .filter(i -> i.id().equals(itemId))
                .findFirst()
                .map(this::toItemResponse)
                .orElse(null)));
    // Completie-detectie (V14): alles afgevinkt → status COMPLETED + LIST_COMPLETED-event.
    if (saved.allCheckedOff() && saved.status() != ShoppingList.Status.COMPLETED) {
      ShoppingList completed =
          new ShoppingList(
              saved.id(),
              saved.householdId(),
              saved.weekStart(),
              ShoppingList.Status.COMPLETED,
              saved.generatedFromMenuId(),
              saved.createdAt(),
              saved.items());
      lists.save(completed);
      events.publish(ListEvent.listCompleted(listId));
    }
    return toResponse(lists.findById(listId, householdId).orElse(saved));
  }

  /** DELETE /api/shopping-lists/{id}/items/{itemId} (SSE ITEM_REMOVED). */
  @Transactional
  public ShoppingListResponse removeItem(UUID householdId, UUID listId, UUID itemId) {
    ShoppingList list = requireList(householdId, listId);
    List<ShoppingList.ListItem> items =
        list.items().stream().filter(i -> !i.id().equals(itemId)).toList();
    if (items.size() == list.items().size()) {
      throw new ShoppingListApiException(
          "Item niet gevonden", ShoppingListApiException.Code.NOT_FOUND, 404);
    }
    ShoppingList updated = withItems(list, items);
    ShoppingList saved = lists.save(updated);
    events.publish(ListEvent.itemRemoved(listId, itemId));
    return toResponse(saved);
  }

  // --- Helpers ---

  private ShoppingList requireList(UUID householdId, UUID listId) {
    return lists
        .findById(listId, householdId)
        .orElseThrow(
            () ->
                new ShoppingListApiException(
                    "Lijst niet gevonden", ShoppingListApiException.Code.NOT_FOUND, 404));
  }

  private ShoppingList withItems(ShoppingList list, List<ShoppingList.ListItem> items) {
    return new ShoppingList(
        list.id(),
        list.householdId(),
        list.weekStart(),
        list.status(),
        list.generatedFromMenuId(),
        list.createdAt(),
        items);
  }

  private static ShoppingList.ListItem withListId(ShoppingList.ListItem item, UUID listId) {
    return new ShoppingList.ListItem(
        item.id(),
        listId,
        item.name(),
        item.quantity(),
        item.unit(),
        item.source(),
        item.productEan13(),
        item.checkedOff(),
        item.checkedBy(),
        item.checkedAt());
  }

  /** Menu − voorraad: per recept-EAN uit het menu die niet in voorraad is (één per EAN). */
  private List<String> missingEansForMenu(UUID householdId, List<UUID> recipeIds) {
    if (recipeIds == null || recipeIds.isEmpty()) {
      return List.of();
    }
    List<String> stocked =
        inventory.stock(householdId).stream().map(InventoryClient.StockItem::ean13).toList();
    return recipeIds.stream()
        .flatMap(recipeId -> recipes.ingredientEans(recipeId, householdId).stream())
        .distinct()
        .filter(ean -> !stocked.contains(ean))
        .toList();
  }

  private static LocalDate thisWeekStart() {
    return LocalDate.now().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
  }

  private ShoppingListResponse toResponse(ShoppingList list) {
    return new ShoppingListResponse(
        list.id(),
        list.householdId(),
        list.weekStart(),
        list.status(),
        list.generatedFromMenuId(),
        list.createdAt(),
        list.items().stream().map(this::toItemResponse).toList());
  }

  private ListItemResponse toItemResponse(ShoppingList.ListItem item) {
    return new ShoppingListDtos.ListItemResponse(
        item.id(),
        item.name(),
        item.quantity(),
        item.unit(),
        item.source(),
        item.productEan13(),
        item.checkedOff(),
        item.checkedBy(),
        item.checkedAt());
  }
}
