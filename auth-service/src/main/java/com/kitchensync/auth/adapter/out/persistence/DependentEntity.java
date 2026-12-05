package com.kitchensync.auth.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;

/**
 * JPA-entity voor dependents (spec §3.2). Allergenen/preferences/notes zijn JSON-arrays in TEXT-
 * kolommen; de string-list-mapping gebeurt in {@link JsonListConverter}.
 */
@Entity
@Table(name = "dependents")
public class DependentEntity {

  @Id private UUID id;

  @Column(name = "household_id", nullable = false)
  private UUID householdId;

  @Column(nullable = false)
  private String name;

  @Column(name = "birth_year")
  private Integer birthYear;

  @Convert(converter = JsonListConverter.class)
  @Column(nullable = false)
  private List<String> allergens;

  @Convert(converter = JsonListConverter.class)
  @Column(nullable = false)
  private List<String> preferences;

  private String notes;

  @Column(name = "managed_by_user_id", nullable = false)
  private UUID managedByUserId;

  protected DependentEntity() {}

  public DependentEntity(
      UUID id,
      UUID householdId,
      String name,
      Integer birthYear,
      List<String> allergens,
      List<String> preferences,
      String notes,
      UUID managedByUserId) {
    this.id = id;
    this.householdId = householdId;
    this.name = name;
    this.birthYear = birthYear;
    this.allergens = allergens;
    this.preferences = preferences;
    this.notes = notes;
    this.managedByUserId = managedByUserId;
  }

  public UUID getId() {
    return id;
  }

  public UUID getHouseholdId() {
    return householdId;
  }

  public String getName() {
    return name;
  }

  public Integer getBirthYear() {
    return birthYear;
  }

  public List<String> getAllergens() {
    return allergens;
  }

  public List<String> getPreferences() {
    return preferences;
  }

  public String getNotes() {
    return notes;
  }

  public UUID getManagedByUserId() {
    return managedByUserId;
  }
}
