package com.kitchensync.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pure domein-tests voor Item (spec §3.3): expiry bij aanmaken uit bewaarregels, herberekening bij
 * location-wijziging, 422-bij-violatie via ForbiddenLocationException, discard.
 */
class ItemTest {

  private static final UUID HH_A = UUID.randomUUID();
  private static final UUID PRODUCT_ID = UUID.randomUUID();
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

  /** Kipfilet: koelkast 3 d ↔ vriezer 180 d. */
  private static Product kipfilet() {
    return Product.createHousehold(
        PRODUCT_ID,
        HH_A,
        "5411188117297",
        "Kipfilet",
        "Vlees",
        null,
        List.of(
            new StorageRule(StorageLocation.FRIDGE, 3),
            new StorageRule(StorageLocation.FREEZER, 180)),
        Set.of(),
        StorageLocation.FRIDGE);
  }

  /** Eieren: nooit in de vriezer. */
  private static Product eieren() {
    return Product.createHousehold(
        UUID.randomUUID(),
        HH_A,
        "5411188112345",
        "Eieren",
        "Zuivel",
        null,
        List.of(new StorageRule(StorageLocation.FRIDGE, 21)),
        Set.of(StorageLocation.FREEZER),
        StorageLocation.FRIDGE);
  }

  private static Item item(Product product, StorageLocation location) {
    return Item.create(
        UUID.randomUUID(), HH_A, product, new BigDecimal("1.5"), "kg", location, TODAY);
  }

  // --- Verval bij aanmaken (spec §3.3: today + shelfLifeDays(location)) ---

  @Test
  void expiryDateIsAddedAtPlusShelfLifeOfTheProductRule() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE);

    assertThat(item.expiryDate()).isEqualTo(TODAY.plusDays(3));
    assertThat(item.location()).isEqualTo(StorageLocation.FRIDGE);
    assertThat(item.status()).isEqualTo(ItemStatus.IN_USE);
  }

  @Test
  void itemWithoutProductRuleHasNoExpiryDate() {
    Product kaas =
        Product.createHousehold(
            UUID.randomUUID(),
            HH_A,
            "8712345678906",
            "Kaas",
            "Zuivel",
            null,
            List.of(),
            Set.of(),
            StorageLocation.FRIDGE);

    Item item = item(kaas, StorageLocation.FRIDGE);

    assertThat(item.expiryDate()).isNull();
  }

  @Test
  void manualItemWithoutProductHasNoExpiryDate() {
    Item item =
        Item.createManual(
            UUID.randomUUID(),
            HH_A,
            "Wrakjes brood",
            new BigDecimal("2"),
            "st",
            StorageLocation.PANTRY,
            TODAY);

    assertThat(item.productId()).isNull();
    assertThat(item.name()).isEqualTo("Wrakjes brood");
    assertThat(item.expiryDate()).isNull();
  }

  // --- Herberekening bij location-wijziging (spec §3.3: vlees 3 d ↔ 180 d) ---

  @Test
  void relocatingRecalculatesExpiryWithTheNewRule() {
    Item inFridge = item(kipfilet(), StorageLocation.FRIDGE);

    Item inFreezer = inFridge.relocateTo(StorageLocation.FREEZER, TODAY, kipfilet());

    assertThat(inFreezer.location()).isEqualTo(StorageLocation.FREEZER);
    assertThat(inFreezer.expiryDate()).isEqualTo(TODAY.plusDays(180));
  }

  @Test
  void relocatingToLocationWithoutRuleClearsExpiry() {
    Item inFridge = item(kipfilet(), StorageLocation.FRIDGE);

    Item inPantry = inFridge.relocateTo(StorageLocation.PANTRY, TODAY, kipfilet());

    assertThat(inPantry.expiryDate()).isNull();
  }

  @Test
  void relocatingToForbiddenLocationIsRejected() {
    Item inFridge = item(eieren(), StorageLocation.FRIDGE);

    assertThatThrownBy(() -> inFridge.relocateTo(StorageLocation.FREEZER, TODAY, eieren()))
        .isInstanceOf(ForbiddenLocationException.class);
  }

  @Test
  void creatingAnItemInAFreebiddenLocationIsRejected() {
    assertThatThrownBy(() -> item(eieren(), StorageLocation.FREEZER))
        .isInstanceOf(ForbiddenLocationException.class);
  }

  @Test
  void relocatingAManualItemKeepsNoExpiry() {
    Item manual =
        Item.createManual(
            UUID.randomUUID(),
            HH_A,
            "Wrakjes brood",
            new BigDecimal("2"),
            "st",
            StorageLocation.PANTRY,
            TODAY);

    Item relocated = manual.relocateTo(StorageLocation.FRIDGE, TODAY, null);

    assertThat(relocated.location()).isEqualTo(StorageLocation.FRIDGE);
    assertThat(relocated.expiryDate()).isNull();
  }

  // --- Patch-bijwerkingen (gebruikersbeslissing slice 3e) ---

  @Test
  void withQuantityUpdatesQuantityAndKeepsTheRest() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE);

    Item patched = item.withQuantity(new BigDecimal("2.5"));

    assertThat(patched.quantity()).isEqualByComparingTo("2.5");
    assertThat(patched.expiryDate()).isEqualTo(item.expiryDate());
    assertThat(patched.location()).isEqualTo(item.location());
  }

  @Test
  void withQuantityRejectsNonPositive() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE);

    assertThatThrownBy(() -> item.withQuantity(BigDecimal.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void withExpiryDateOverridesTheComputedExpiry() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE); // expiry = TODAY + 3

    Item patched = item.withExpiryDate(TODAY.plusDays(10));

    assertThat(patched.expiryDate()).isEqualTo(TODAY.plusDays(10));
    assertThat(patched.quantity()).isEqualTo(item.quantity());
  }

  @Test
  void manualItemCanReceiveExpiryFromTheLabel() {
    Item manual =
        Item.createManual(
            UUID.randomUUID(),
            HH_A,
            "Wrakjes brood",
            new BigDecimal("2"),
            "st",
            StorageLocation.PANTRY,
            TODAY);

    Item patched = manual.withExpiryDate(TODAY.plusDays(4));

    assertThat(patched.expiryDate()).isEqualTo(TODAY.plusDays(4));
    assertThat(patched.productId()).isNull();
  }

  // --- Discard (spec §4.3: POST /api/items/{id}/discard) ---

  @Test
  void discardTransitionsToDiscarded() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE);

    Item discarded = item.discard();

    assertThat(discarded.status()).isEqualTo(ItemStatus.DISCARDED);
  }

  @Test
  void onlyInUseItemsCanBeDiscarded() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE).discard();

    assertThatThrownBy(item::discard).isInstanceOf(IllegalStateException.class);
  }

  // --- Expiring-detectie (scheduler + GET-filter expiringWithin) ---

  @Test
  void expiringWithinFindsItemsExpiringInsideTheWindow() {
    Item item = item(kipfilet(), StorageLocation.FRIDGE); // expiry = TODAY + 3

    assertThat(item.isExpiringWithin(3, TODAY)).isTrue();
    assertThat(item.isExpiringWithin(2, TODAY)).isFalse();
    assertThat(item.isExpiringWithin(30, TODAY)).isTrue();
  }

  @Test
  void itemWithoutExpiryIsNeverExpiring() {
    Item manual =
        Item.createManual(
            UUID.randomUUID(),
            HH_A,
            "Wrakjes brood",
            new BigDecimal("2"),
            "st",
            StorageLocation.PANTRY,
            TODAY);

    assertThat(manual.isExpiringWithin(30, TODAY)).isFalse();
  }
}
