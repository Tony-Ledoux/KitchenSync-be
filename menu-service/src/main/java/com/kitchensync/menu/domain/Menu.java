package com.kitchensync.menu.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Aggregate {@code Menu} (spec §3.5, Menu-context): één weekmenu per huishouden per week-start.
 * Immutable; mutaties gebeuren via {@link MenuFactory}-achtige use-cases (nieuw menu + items). De
 * {@code recipeId}'s verwijzen naar de recipe-context (UBB: menu "kent" recepten niet zelf —
 * details komen via de recipe-client). Tenant-isolatie: alle queries filteren op {@code
 * householdId}.
 */
public record Menu(
    UUID id,
    UUID householdId,
    LocalDate weekStart,
    Engine engine,
    Instant createdAt,
    List<MenuItem> items) {

  public Menu {
    items = List.copyOf(items);
  }

  /** Welke strategie het menu heeft gegenereerd (spec §5.1). */
  public enum Engine {
    RULES,
    LLM
  }

  /** Één dag-portie in het weekmenu (dag 1 = maandag t/m 7 = zondag). */
  public record MenuItem(
      UUID id, UUID menuId, int dayOfWeek, UUID recipeId, int servings, String note) {
    public MenuItem {
      if (dayOfWeek < 1 || dayOfWeek > 7) {
        throw new IllegalArgumentException("dayOfWeek moet 1-7 zijn");
      }
      if (servings < 1) {
        throw new IllegalArgumentException("servings moet >= 1 zijn");
      }
    }
  }

  /** Items voor één dag (1-7), in toevoegvolgorde. */
  public List<MenuItem> itemsForDay(int dayOfWeek) {
    return items.stream().filter(i -> i.dayOfWeek() == dayOfWeek).toList();
  }
}
