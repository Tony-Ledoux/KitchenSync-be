package com.kitchensync.auth.application;

import com.kitchensync.auth.domain.Dependent;
import com.kitchensync.auth.domain.DependentRepository;
import com.kitchensync.auth.domain.MemberPreferences;
import com.kitchensync.auth.domain.MemberPreferencesRepository;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Interne diet-profiles (spec §4.7 + V16, docs/open-questions-fase4-5.md): alle leden + dependents
 * van één huishouden met allergieën/preferenties/dislikes — de input voor de menu-engine (fase 5,
 * §5.2). Tenant-isolatie: alleen het opgegeven huishouden.
 */
@Service
public class DietProfilesUseCases {

  private final UserRepository users;
  private final MembershipRepository memberships;
  private final DependentRepository dependents;
  private final MemberPreferencesRepository preferences;

  public DietProfilesUseCases(
      UserRepository users,
      MembershipRepository memberships,
      DependentRepository dependents,
      MemberPreferencesRepository preferences) {
    this.users = users;
    this.memberships = memberships;
    this.dependents = dependents;
    this.preferences = preferences;
  }

  /** Alle dieetprofielen van het huishouden: leden (uit member_preferences) + dependents. */
  @Transactional(readOnly = true)
  public List<DietProfile> dietProfilesForHousehold(UUID householdId) {
    List<DietProfile> profiles = new ArrayList<>();
    for (Membership membership : memberships.findByHouseholdId(householdId)) {
      User user = users.findById(membership.userId()).orElse(null);
      if (user == null) {
        continue;
      }
      MemberPreferences memberPrefs =
          preferences.findByUserIdAndHouseholdId(membership.userId(), householdId).orElse(null);
      profiles.add(
          new DietProfile(
              "MEMBER",
              user.id(),
              user.displayName(),
              memberPrefs == null ? List.of() : memberPrefs.allergens(),
              memberPrefs == null ? List.of() : memberPrefs.preferences(),
              memberPrefs == null ? List.of() : memberPrefs.dislikes()));
    }
    for (Dependent dependent : dependents.findByHouseholdId(householdId)) {
      profiles.add(
          new DietProfile(
              "DEPENDENT",
              dependent.id(),
              dependent.name(),
              dependent.allergens(),
              dependent.preferences(),
              List.of()));
    }
    return profiles;
  }

  /** Read-model-record: één profiel (lid of dependent) met dieet-sets. */
  public record DietProfile(
      String kind,
      UUID id,
      String displayName,
      List<String> allergens,
      List<String> preferences,
      List<String> dislikes) {}
}
