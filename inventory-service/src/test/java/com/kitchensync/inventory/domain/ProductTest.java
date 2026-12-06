package com.kitchensync.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pure domein-tests voor Product (spec §3.3): scope-model, bewaarregels, forbidden locations en de
 * submit/approve/reject/fork-overgangen. Geen mocks, geen Spring.
 */
class ProductTest {

  private static final UUID HH_A = UUID.randomUUID();
  private static final UUID HH_B = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();

  /** Vlees: koelkast 3 d ↔ vriezer 180 d (spec §3.3 voorbeeld). */
  private static Product kipfilet(UUID householdId) {
    return Product.createHousehold(
        UUID.randomUUID(),
        householdId,
        "5411188117297",
        "Kipfilet",
        "Vlees",
        "Vers kipfilet",
        List.of(
            new StorageRule(StorageLocation.FRIDGE, 3),
            new StorageRule(StorageLocation.FREEZER, 180)),
        Set.of(),
        StorageLocation.FRIDGE);
  }

  /** Eieren: nooit in de vriezer (spec §3.3 voorbeeld). */
  private static Product eieren(UUID householdId) {
    return Product.createHousehold(
        UUID.randomUUID(),
        householdId,
        "5411188112345",
        "Eieren",
        "Zuivel",
        "Doos eieren",
        List.of(new StorageRule(StorageLocation.FRIDGE, 21)),
        Set.of(StorageLocation.FREEZER),
        StorageLocation.FRIDGE);
  }

  private static Product global() {
    return Product.createGlobal(
        UUID.randomUUID(),
        "8712345678906",
        "Volle melk",
        "Zuivel",
        "Houdbare volle melk",
        List.of(new StorageRule(StorageLocation.FRIDGE, 5)),
        Set.of(),
        StorageLocation.FRIDGE);
  }

  // --- Effectieve catalogus (spec §3.3: GLOBAL + eigen HOUSEHOLD + eigen PENDING) ---

  @Test
  void householdProductIsEffectiveOnlyForItsOwnerHousehold() {
    Product product = kipfilet(HH_A);

    assertThat(product.isEffectiveFor(HH_A)).isTrue();
    assertThat(product.isEffectiveFor(HH_B)).isFalse();
  }

  @Test
  void globalProductIsEffectiveForEveryHousehold() {
    Product product = global();

    assertThat(product.isEffectiveFor(HH_A)).isTrue();
    assertThat(product.isEffectiveFor(HH_B)).isTrue();
  }

  @Test
  void pendingProductIsEffectiveOnlyForTheSubmittingHousehold() {
    Product product = kipfilet(HH_A).submitForReview(USER);

    assertThat(product.scope()).isEqualTo(Scope.PENDING);
    assertThat(product.isEffectiveFor(HH_A)).isTrue();
    assertThat(product.isEffectiveFor(HH_B)).isFalse();
  }

  // --- Bewaarregels ---

  @Test
  void shelfLifeDaysComesFromTheRuleForThatLocation() {
    Product product = kipfilet(HH_A);

    assertThat(product.shelfLifeDaysFor(StorageLocation.FRIDGE))
        .isEqualTo(java.util.OptionalInt.of(3));
    assertThat(product.shelfLifeDaysFor(StorageLocation.FREEZER))
        .isEqualTo(java.util.OptionalInt.of(180));
    assertThat(product.shelfLifeDaysFor(StorageLocation.PANTRY)).isEmpty();
  }

  @Test
  void forbiddenLocationIsRejected() {
    Product product = eieren(HH_A);

    assertThat(product.canBeStoredAt(StorageLocation.FRIDGE)).isTrue();
    assertThat(product.canBeStoredAt(StorageLocation.FREEZER)).isFalse();
  }

  @Test
  void defaultLocationMayNotBeForbidden() {
    assertThatThrownBy(
            () ->
                Product.createHousehold(
                    UUID.randomUUID(),
                    HH_A,
                    "5411188112345",
                    "Eieren",
                    "Zuivel",
                    null,
                    List.of(new StorageRule(StorageLocation.FRIDGE, 21)),
                    Set.of(StorageLocation.FRIDGE),
                    StorageLocation.FRIDGE))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void ean13MustHaveThirteenDigits() {
    assertThatThrownBy(
            () ->
                Product.createHousehold(
                    UUID.randomUUID(),
                    HH_A,
                    "123",
                    "Test",
                    "Zuivel",
                    null,
                    List.of(),
                    Set.of(),
                    StorageLocation.FRIDGE))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // --- Scope-overgangen: submit → approve/reject (spec §4.2/§4.3) ---

  @Test
  void submitForReviewTransitionsHouseholdToPendingWithAudit() {
    Product product = kipfilet(HH_A).submitForReview(USER);

    assertThat(product.scope()).isEqualTo(Scope.PENDING);
    assertThat(product.submittedByUserId()).isEqualTo(USER);
    assertThat(product.submittedAt()).isNotNull();
    assertThat(product.ownerHouseholdId()).isEqualTo(HH_A);
  }

  @Test
  void onlyHouseholdOrPendingProductsCanSubmitForReview() {
    assertThatThrownBy(() -> global().submitForReview(USER))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void approveTransitionsPendingToGlobalAndClearsOwner() {
    Product approved = kipfilet(HH_A).submitForReview(USER).approve();

    assertThat(approved.scope()).isEqualTo(Scope.GLOBAL);
    assertThat(approved.ownerHouseholdId()).isNull();
    // Audit blijft bewaard wie de entry indiende.
    assertThat(approved.submittedByUserId()).isEqualTo(USER);
  }

  @Test
  void onlyPendingProductsCanBeApproved() {
    assertThatThrownBy(() -> kipfilet(HH_A).approve()).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectTransitionsPendingBackToHouseholdWithReason() {
    Product rejected = kipfilet(HH_A).submitForReview(USER).reject("Dubbele EAN in catalogus");

    assertThat(rejected.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(rejected.rejectionReason()).isEqualTo("Dubbele EAN in catalogus");
    assertThat(rejected.ownerHouseholdId()).isEqualTo(HH_A);
  }

  // --- Fork (spec §4.3: kopie van GLOBAL → eigen HOUSEHOLD-entry) ---

  @Test
  void forkCreatesHouseholdCopyWithoutEanWithOrigin() {
    Product original = global();
    UUID newId = UUID.randomUUID();
    Product fork = Product.fork(newId, original, HH_A);

    assertThat(fork.id()).isEqualTo(newId);
    assertThat(fork.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(fork.ownerHouseholdId()).isEqualTo(HH_A);
    assertThat(fork.forkedFromProductId()).isEqualTo(original.id());
    // Gebruikersbeslissing slice 3d: een fork is een privé-variant ZONDER EAN —
    // de EAN hoort bij de GLOBAL-bron.
    assertThat(fork.ean13()).isNull();
    assertThat(fork.name()).isEqualTo(original.name());
  }

  @Test
  void restoreRoundTripsAllFields() {
    Product original = kipfilet(HH_A).submitForReview(USER).reject("test");
    // reject geeft HOUSEHOLD terug; restore moet alle velden bewaren.
    Product restored =
        Product.restore(
            original.id(),
            original.ean13(),
            original.name(),
            original.category(),
            original.description(),
            original.scope(),
            original.ownerHouseholdId(),
            original.submittedByUserId(),
            original.submittedAt(),
            original.rejectionReason(),
            original.storageRules(),
            original.forbiddenLocations(),
            original.defaultLocation(),
            original.forkedFromProductId(),
            original.allergens());

    assertThat(restored).usingRecursiveComparison().isEqualTo(original);
  }
}
