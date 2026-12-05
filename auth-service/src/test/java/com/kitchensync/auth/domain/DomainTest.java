package com.kitchensync.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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

  // ---------- RefreshToken (fase 2f', spec §4.1.1) ----------

  @Test
  void refreshTokenIsUsableUntilExpiryAndGetsRevoked() {
    Instant now = Instant.now();
    RefreshToken token =
        RefreshToken.issue(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "hash", now);

    assertThat(token.isUsableAt(now)).isTrue();
    assertThat(token.expiresAt()).isEqualTo(now.plus(RefreshToken.TTL));
    assertThat(token.revokedAt()).isNull();

    RefreshToken revoked = token.revoke(now.plusSeconds(60));
    assertThat(revoked.isUsableAt(now.plusSeconds(60))).isFalse();
    // Immutable: het origineel blijft herbruikbaar.
    assertThat(token.revokedAt()).isNull();
  }

  @Test
  void revokedTokenStaysRevokedOnSecondRevoke() {
    Instant now = Instant.now();
    RefreshToken revoked =
        RefreshToken.issue(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "hash", now)
            .revoke(now);

    RefreshToken again = revoked.revoke(now.plusSeconds(1));
    assertThat(again.revokedAt()).isEqualTo(revoked.revokedAt());
  }

  @Test
  void expiredTokenIsNotUsableEvenWithoutRevoke() {
    Instant issue = Instant.now().minus(RefreshToken.TTL).minusSeconds(60);
    RefreshToken token =
        RefreshToken.issue(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "hash", issue);

    assertThat(token.revokedAt()).isNull();
    assertThat(token.isUsableAt(Instant.now())).isFalse();
  }
}
