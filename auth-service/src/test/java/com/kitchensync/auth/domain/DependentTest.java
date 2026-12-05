package com.kitchensync.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domein-tests voor Dependent — geen mocks, geen Spring (spec §3.1/§3.2). */
class DependentTest {

  @Test
  void dependentKeepsItsProfile() {
    UUID id = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();
    UUID managerId = UUID.randomUUID();

    Dependent dependent =
        new Dependent(
            id,
            householdId,
            "Miel",
            2019,
            List.of("noten", "eieren"),
            List.of("pizza", "soep"),
            "Eet niet graag prei",
            managerId);

    assertThat(dependent.id()).isEqualTo(id);
    assertThat(dependent.householdId()).isEqualTo(householdId);
    assertThat(dependent.name()).isEqualTo("Miel");
    assertThat(dependent.birthYear()).isEqualTo(2019);
    assertThat(dependent.allergens()).containsExactly("noten", "eieren");
    assertThat(dependent.preferences()).containsExactly("pizza", "soep");
    assertThat(dependent.notes()).isEqualTo("Eet niet graag prei");
    assertThat(dependent.managedByUserId()).isEqualTo(managerId);
  }

  @Test
  void listsAreDefensiveCopies() {
    List<String> allergens = new java.util.ArrayList<>(List.of("noten"));
    Dependent dependent =
        new Dependent(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Miel",
            null,
            allergens,
            List.of(),
            null,
            UUID.randomUUID());

    allergens.add("peanut"); // externe mutatie mag het domeinobject niet wijzigen
    assertThat(dependent.allergens()).containsExactly("noten");
  }

  @Test
  void birthYearIsOptionalButSane() {
    Dependent noYear =
        new Dependent(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Jantje",
            null,
            List.of(),
            List.of(),
            null,
            UUID.randomUUID());
    assertThat(noYear.birthYear()).isNull();

    assertThatThrownBy(
            () ->
                new Dependent(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "Jan",
                    1800,
                    List.of(),
                    List.of(),
                    null,
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void updateProducesNewInstanceWithoutTouchingOriginal() {
    Dependent original =
        new Dependent(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Miel",
            2019,
            List.of("noten"),
            List.of(),
            null,
            UUID.randomUUID());

    Dependent updated = original.updateName("Milou");

    assertThat(updated.name()).isEqualTo("Milou");
    assertThat(original.name()).isEqualTo("Miel");
    assertThat(updated.id()).isEqualTo(original.id());
    assertThat(updated.allergens()).isEqualTo(original.allergens());
  }
}
