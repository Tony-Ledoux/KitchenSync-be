package com.kitchensync.auth.domain;

import java.util.List;
import java.util.UUID;

/**
 * Eigen dieet-profiel van een lid binnen één huishouden (spec §3.2: member_preferences). Immutable;
 * allégeen/preferenties/dislikes zijn lists die mee tellen in de menu-engine (fase 5).
 */
public final class MemberPreferences {

  private final UUID userId;
  private final UUID householdId;
  private final List<String> allergens;
  private final List<String> preferences;
  private final List<String> dislikes;

  public MemberPreferences(
      UUID userId,
      UUID householdId,
      List<String> allergens,
      List<String> preferences,
      List<String> dislikes) {
    this.userId = userId;
    this.householdId = householdId;
    this.allergens = List.copyOf(allergens);
    this.preferences = List.copyOf(preferences);
    this.dislikes = List.copyOf(dislikes);
  }

  public UUID userId() {
    return userId;
  }

  public UUID householdId() {
    return householdId;
  }

  public List<String> allergens() {
    return allergens;
  }

  public List<String> preferences() {
    return preferences;
  }

  public List<String> dislikes() {
    return dislikes;
  }
}
