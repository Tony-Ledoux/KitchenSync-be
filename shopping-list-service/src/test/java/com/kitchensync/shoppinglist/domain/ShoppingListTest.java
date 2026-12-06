package com.kitchensync.shoppinglist.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domein-tests: ShoppingList-invarianten + afvink-semantiek + completie-detectie. */
class ShoppingListTest {

  private static ShoppingList.ListItem item(String name, String ean, boolean checked) {
    return new ShoppingList.ListItem(
        UUID.randomUUID(),
        UUID.randomUUID(),
        name,
        BigDecimal.ONE,
        "stuks",
        ean == null ? ShoppingList.Source.MANUAL : ShoppingList.Source.MENU,
        ean,
        checked,
        checked ? UUID.randomUUID() : null,
        checked ? Instant.now() : null);
  }

  private static ShoppingList list(ShoppingList.ListItem... items) {
    return new ShoppingList(
        UUID.randomUUID(),
        UUID.randomUUID(),
        LocalDate.of(2026, 12, 7),
        ShoppingList.Status.ACTIVE,
        null,
        Instant.now(),
        List.of(items));
  }

  @Test
  void quantityBelowZeroIsRejected() {
    assertThatThrownBy(
            () ->
                new ShoppingList.ListItem(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "X",
                    new BigDecimal("-1"),
                    null,
                    ShoppingList.Source.MANUAL,
                    null,
                    false,
                    null,
                    null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void blankNameIsRejected() {
    assertThatThrownBy(
            () ->
                new ShoppingList.ListItem(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "  ",
                    BigDecimal.ONE,
                    null,
                    ShoppingList.Source.MANUAL,
                    null,
                    false,
                    null,
                    null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void checkedOffBySetsStateAndAudit() {
    ShoppingList.ListItem item = item("Melk", "8710000000000", false);
    UUID userId = UUID.randomUUID();
    Instant at = Instant.now();

    ShoppingList.ListItem checked = item.checkedOffBy(userId, at);

    assertThat(checked.checkedOff()).isTrue();
    assertThat(checked.checkedBy()).isEqualTo(userId);
    assertThat(checked.checkedAt()).isEqualTo(at);
    // Immutable: het origineel blijft ongewijzigd.
    assertThat(item.checkedOff()).isFalse();
  }

  @Test
  void uncheckedResetsAudit() {
    ShoppingList.ListItem checked = item("Melk", "8710000000000", true);
    ShoppingList.ListItem unchecked = checked.unchecked();
    assertThat(unchecked.checkedOff()).isFalse();
    assertThat(unchecked.checkedBy()).isNull();
    assertThat(unchecked.checkedAt()).isNull();
  }

  @Test
  void allCheckedOffIsFalseWhenEmptyOrPartiallyChecked() {
    assertThat(list().allCheckedOff()).isFalse(); // leeg = niet compleet
    assertThat(list(item("A", null, true), item("B", null, false)).allCheckedOff()).isFalse();
    assertThat(list(item("A", null, true), item("B", null, true)).allCheckedOff()).isTrue();
  }

  @Test
  void itemsWithEanFiltersByEan() {
    ShoppingList list =
        list(item("Melk", "8710000000000", false), item("Brood", "8710000000017", false));
    assertThat(list.itemsWithEan("8710000000000")).hasSize(1);
    assertThat(list.itemsWithEan("8719999999999")).isEmpty();
  }
}
