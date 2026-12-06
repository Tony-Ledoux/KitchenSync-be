package com.kitchensync.shoppinglist.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Aggregate {@code ShoppingList} (spec §3.6): één lijstaangelegenheid per huishouden per week.
 * Immutable; mutaties gebeuren via de use-case (nieuw item, afvinken, verwijderen,
 * completie-detectie). {@code generatedFromMenuId} is een loss reference naar de menu-context (UBB:
 * de lijst "kent" menu's niet zelf). Tenant-isolatie: alle queries filteren op {@code householdId}.
 */
public record ShoppingList(
    UUID id,
    UUID householdId,
    LocalDate weekStart,
    Status status,
    UUID generatedFromMenuId,
    Instant createdAt,
    List<ListItem> items) {

  public ShoppingList {
    items = List.copyOf(items);
  }

  /** Levenscyclus van een lijst (spec §3.6). */
  public enum Status {
    DRAFT,
    ACTIVE,
    COMPLETED
  }

  /** Herkomst van een item (spec §4.6): automatisch uit menu/recept of handmatig. */
  public enum Source {
    MENU,
    RECIPE,
    MANUAL
  }

  /** Én item op de lijst; afvink-state + wie/wanneer. */
  public record ListItem(
      UUID id,
      UUID listId,
      String name,
      BigDecimal quantity,
      String unit,
      Source source,
      String productEan13,
      boolean checkedOff,
      UUID checkedBy,
      Instant checkedAt) {

    public ListItem {
      if (quantity == null || quantity.signum() < 0) {
        throw new IllegalArgumentException("quantity moet >= 0 zijn");
      }
      if (name == null || name.isBlank()) {
        throw new IllegalArgumentException("name is vereist");
      }
    }

    /** Item afvinken ( wie + wanneer ); immutable-updates via de use-case. */
    public ListItem checkedOffBy(UUID userId, Instant at) {
      return new ListItem(id, listId, name, quantity, unit, source, productEan13, true, userId, at);
    }

    /** Afvinken ongedaan maken. */
    public ListItem unchecked() {
      return new ListItem(
          id, listId, name, quantity, unit, source, productEan13, false, null, null);
    }
  }

  /** Alle items afgevinkt → lijst compleet (spec §4.6 LIST_COMPLETED). */
  public boolean allCheckedOff() {
    return !items.isEmpty() && items.stream().allMatch(ListItem::checkedOff);
  }

  /** Item-op-hoogte van één product-EAN (generate-deduplicatie). */
  public List<ListItem> itemsWithEan(String ean) {
    List<ListItem> result = new ArrayList<>();
    for (ListItem item : items) {
      if (ean.equals(item.productEan13())) {
        result.add(item);
      }
    }
    return result;
  }
}
