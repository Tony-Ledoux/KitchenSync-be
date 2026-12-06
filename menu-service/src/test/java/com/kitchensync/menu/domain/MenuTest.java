package com.kitchensync.menu.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domein-tests: Menu-invarianten (day 1-7, servings >= 1) + day-lookup. */
class MenuTest {

  private static Menu.MenuItem item(int day, UUID recipeId) {
    return new Menu.MenuItem(UUID.randomUUID(), UUID.randomUUID(), day, recipeId, 2, null);
  }

  @Test
  void dayOfWeekOutsideOneToSevenIsRejected() {
    assertThatThrownBy(() -> item(0, UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> item(8, UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void servingsBelowOneIsRejected() {
    assertThatThrownBy(
            () ->
                new Menu.MenuItem(
                    UUID.randomUUID(), UUID.randomUUID(), 1, UUID.randomUUID(), 0, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void itemsForDayFiltersByDay() {
    UUID recipeA = UUID.randomUUID();
    UUID recipeB = UUID.randomUUID();
    Menu menu =
        new Menu(
            UUID.randomUUID(),
            UUID.randomUUID(),
            LocalDate.of(2026, 12, 7),
            Menu.Engine.RULES,
            Instant.now(),
            List.of(item(1, recipeA), item(2, recipeB), item(1, recipeB)));

    assertThat(menu.itemsForDay(1)).hasSize(2);
    assertThat(menu.itemsForDay(2)).hasSize(1);
    assertThat(menu.itemsForDay(3)).isEmpty();
  }

  @Test
  void itemsListIsImmutableCopy() {
    Menu menu =
        new Menu(
            UUID.randomUUID(),
            UUID.randomUUID(),
            LocalDate.of(2026, 12, 7),
            Menu.Engine.RULES,
            Instant.now(),
            List.of(item(1, UUID.randomUUID())));
    assertThatThrownBy(() -> menu.items().add(item(2, UUID.randomUUID())))
        .isInstanceOf(UnsupportedOperationException.class);
  }
}
