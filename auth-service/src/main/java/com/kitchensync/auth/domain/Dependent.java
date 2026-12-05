package com.kitchensync.auth.domain;

import java.util.List;
import java.util.UUID;

/**
 * Kind zonder account, beheerd door de leden van een huishouden (spec §3.1). Voorkeuren/allergenen
 * tellen mee in de menu-engine (fase 5). Immutable; {@link #updateName} en {@link #updateProfile}
 * geven nieuwe instanties.
 */
public final class Dependent {

  private static final int MIN_BIRTH_YEAR = 1900;

  private final UUID id;
  private final UUID householdId;
  private final String name;
  private final Integer birthYear;
  private final List<String> allergens;
  private final List<String> preferences;
  private final String notes;
  private final UUID managedByUserId;

  public Dependent(
      UUID id,
      UUID householdId,
      String name,
      Integer birthYear,
      List<String> allergens,
      List<String> preferences,
      String notes,
      UUID managedByUserId) {
    if (birthYear != null && birthYear < MIN_BIRTH_YEAR) {
      throw new IllegalArgumentException("BirthYear onwaarschijnlijk: " + birthYear);
    }
    this.id = id;
    this.householdId = householdId;
    this.name = name;
    this.birthYear = birthYear;
    this.allergens = List.copyOf(allergens);
    this.preferences = List.copyOf(preferences);
    this.notes = notes;
    this.managedByUserId = managedByUserId;
  }

  /** Naam wijzigen — nieuw object, origineel intact. */
  public Dependent updateName(String newName) {
    return new Dependent(
        id, householdId, newName, birthYear, allergens, preferences, notes, managedByUserId);
  }

  /** Volledig profiel wijzigen — nieuw object, origineel intact. */
  public Dependent updateProfile(
      String newName,
      Integer newBirthYear,
      List<String> newAllergens,
      List<String> newPreferences,
      String newNotes) {
    return new Dependent(
        id,
        householdId,
        newName,
        newBirthYear,
        newAllergens,
        newPreferences,
        newNotes,
        managedByUserId);
  }

  public UUID id() {
    return id;
  }

  public UUID householdId() {
    return householdId;
  }

  public String name() {
    return name;
  }

  public Integer birthYear() {
    return birthYear;
  }

  public List<String> allergens() {
    return allergens;
  }

  public List<String> preferences() {
    return preferences;
  }

  public String notes() {
    return notes;
  }

  public UUID managedByUserId() {
    return managedByUserId;
  }
}
