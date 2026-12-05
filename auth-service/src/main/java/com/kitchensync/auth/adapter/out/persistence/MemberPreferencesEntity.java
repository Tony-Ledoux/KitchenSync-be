package com.kitchensync.auth.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA-entity voor member_preferences (spec §3.2): samengestelde PK (user_id, household_id);
 * list-velden via {@link JsonListConverter} in TEXT-kolommen.
 */
@Entity
@Table(name = "member_preferences")
@IdClass(MemberPreferencesEntity.Pk.class)
public class MemberPreferencesEntity {

  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Id
  @Column(name = "household_id")
  private UUID householdId;

  @Convert(converter = JsonListConverter.class)
  @Column(nullable = false)
  private List<String> allergens;

  @Convert(converter = JsonListConverter.class)
  @Column(nullable = false)
  private List<String> preferences;

  @Convert(converter = JsonListConverter.class)
  @Column(nullable = false)
  private List<String> dislikes;

  protected MemberPreferencesEntity() {}

  public MemberPreferencesEntity(
      UUID userId,
      UUID householdId,
      List<String> allergens,
      List<String> preferences,
      List<String> dislikes) {
    this.userId = userId;
    this.householdId = householdId;
    this.allergens = allergens;
    this.preferences = preferences;
    this.dislikes = dislikes;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getHouseholdId() {
    return householdId;
  }

  public List<String> getAllergens() {
    return allergens;
  }

  public List<String> getPreferences() {
    return preferences;
  }

  public List<String> getDislikes() {
    return dislikes;
  }

  /** Samengestelde sleutel (equals/hashCode vereist voor @IdClass). */
  public static class Pk implements Serializable {
    private UUID userId;
    private UUID householdId;

    public Pk() {}

    public Pk(UUID userId, UUID householdId) {
      this.userId = userId;
      this.householdId = householdId;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (!(o instanceof Pk other)) {
        return false;
      }
      return Objects.equals(userId, other.userId) && Objects.equals(householdId, other.householdId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(userId, householdId);
    }
  }
}
