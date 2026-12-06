package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.kitchensync.auth.application.DietProfilesUseCases;
import com.kitchensync.auth.application.DietProfilesUseCases.DietProfile;
import com.kitchensync.auth.domain.Dependent;
import com.kitchensync.auth.domain.DependentRepository;
import com.kitchensync.auth.domain.MemberPreferences;
import com.kitchensync.auth.domain.MemberPreferencesRepository;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * V16 (fase 5): interne diet-profiles — alle leden + dependents van één huishouden met
 * allergieën/preferenties/dislikes (input menu-engine §5.2). Pure Mockito: de use-case leest via
 * repositories.
 */
class DietProfilesUseCasesTest {

  private final UUID householdId = UUID.randomUUID();
  private final UUID userIdA = UUID.randomUUID();
  private final UUID userIdB = UUID.randomUUID();
  private final UUID dependentId = UUID.randomUUID();

  private DietProfilesUseCases useCases;

  @BeforeEach
  void setup() {
    UserRepository users = org.mockito.Mockito.mock(UserRepository.class);
    MembershipRepository memberships = org.mockito.Mockito.mock(MembershipRepository.class);
    DependentRepository dependents = org.mockito.Mockito.mock(DependentRepository.class);
    MemberPreferencesRepository preferences =
        org.mockito.Mockito.mock(MemberPreferencesRepository.class);
    useCases = new DietProfilesUseCases(users, memberships, dependents, preferences);

    when(users.findById(userIdA))
        .thenReturn(Optional.of(new User(userIdA, "a@t.be", "hash", "Lid A", null)));
    when(users.findById(userIdB))
        .thenReturn(Optional.of(new User(userIdB, "b@t.be", "hash", "Lid B", null)));
    when(memberships.findByHouseholdId(householdId))
        .thenReturn(
            List.of(
                new Membership(UUID.randomUUID(), userIdA, householdId, null),
                new Membership(UUID.randomUUID(), userIdB, householdId, null)));
    when(preferences.findByUserIdAndHouseholdId(userIdA, householdId))
        .thenReturn(
            Optional.of(
                new MemberPreferences(
                    userIdA, householdId, List.of("noten"), List.of("vegan"), List.of("prei"))));
    when(preferences.findByUserIdAndHouseholdId(userIdB, householdId)).thenReturn(Optional.empty());
    when(dependents.findByHouseholdId(householdId))
        .thenReturn(
            List.of(
                new Dependent(
                    dependentId,
                    householdId,
                    "Kind",
                    2018,
                    List.of("eieren"),
                    List.of(),
                    null,
                    userIdA)));
  }

  @Test
  void profilesIncludeMembersAndDependents() {
    List<DietProfile> profiles = useCases.dietProfilesForHousehold(householdId);

    assertThat(profiles).hasSize(3);
    assertThat(profiles)
        .anySatisfy(
            p -> {
              assertThat(p.kind()).isEqualTo("MEMBER");
              assertThat(p.id()).isEqualTo(userIdA);
              assertThat(p.allergens()).containsExactly("noten");
              assertThat(p.preferences()).containsExactly("vegan");
              assertThat(p.dislikes()).containsExactly("prei");
            });
    assertThat(profiles)
        .anySatisfy(
            p -> {
              assertThat(p.kind()).isEqualTo("MEMBER");
              assertThat(p.id()).isEqualTo(userIdB);
              assertThat(p.allergens()).isEmpty();
            });
    assertThat(profiles)
        .anySatisfy(
            p -> {
              assertThat(p.kind()).isEqualTo("DEPENDENT");
              assertThat(p.id()).isEqualTo(dependentId);
              assertThat(p.allergens()).containsExactly("eieren");
            });
  }

  @Test
  void unknownHouseholdIsEmpty() {
    List<DietProfile> profiles = useCases.dietProfilesForHousehold(UUID.randomUUID());
    assertThat(profiles).isEmpty();
  }
}
