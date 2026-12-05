package com.kitchensync.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domein-tests — geen mocks, geen Spring. */
class DomainTest {

  @Test
  void userKeepsItsIdentity() {
    UUID id = UUID.randomUUID();
    User user = new User(id, "Jan@Example.BE", "hash", "Jan", GlobalRole.USER);

    assertThat(user.id()).isEqualTo(id);
    assertThat(user.email()).isEqualTo("Jan@Example.BE");
    assertThat(user.displayName()).isEqualTo("Jan");
    assertThat(user.globalRole()).isEqualTo(GlobalRole.USER);
    assertThat(user.createdAt()).isNotNull();
  }

  @Test
  void householdTracksCreator() {
    UUID id = UUID.randomUUID();
    UUID creator = UUID.randomUUID();
    Household household = new Household(id, "Familie Peeters", creator);

    assertThat(household.id()).isEqualTo(id);
    assertThat(household.name()).isEqualTo("Familie Peeters");
    assertThat(household.createdByUserId()).isEqualTo(creator);
  }

  @Test
  void membershipLinksUserToHouseholdWithRole() {
    UUID userId = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();
    Membership membership =
        new Membership(UUID.randomUUID(), userId, householdId, MemberRole.OWNER);

    assertThat(membership.userId()).isEqualTo(userId);
    assertThat(membership.householdId()).isEqualTo(householdId);
    assertThat(membership.role()).isEqualTo(MemberRole.OWNER);
    assertThat(membership.joinedAt()).isNotNull();
  }
}
