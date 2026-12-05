package com.kitchensync.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domein-tests voor Invite — geen mocks, geen Spring (spec §3.2: TTL 7d, single-use). */
class InviteTest {

  private static Invite invite(MemberRole role) {
    return Invite.issue(
        UUID.randomUUID().toString(),
        UUID.randomUUID(),
        "mei@voorbeeld.be",
        role,
        UUID.randomUUID());
  }

  @Test
  void issueCreatesPendingInviteWithSevenDayTtl() {
    Instant before = Instant.now();
    Invite invite = invite(MemberRole.MEMBER);

    assertThat(invite.status()).isEqualTo(InviteStatus.PENDING);
    assertThat(invite.expiresAt())
        .isAfterOrEqualTo(before.plus(7, ChronoUnit.DAYS))
        .isBefore(Instant.now().plus(7, ChronoUnit.DAYS).plusSeconds(5));
    assertThat(invite.role()).isEqualTo(MemberRole.MEMBER);
  }

  @Test
  void pendingUnexpiredInviteIsUsable() {
    Invite invite = invite(MemberRole.MEMBER);
    assertThat(invite.isUsableAt(Instant.now())).isTrue();
  }

  @Test
  void expiredInviteIsNotUsable() {
    Invite invite = invite(MemberRole.MEMBER);
    assertThat(invite.isUsableAt(invite.expiresAt().plus(Duration.ofSeconds(1)))).isFalse();
    assertThat(invite.isUsableAt(invite.expiresAt())).isFalse();
  }

  @Test
  void revokedInviteIsNotUsableEvenBeforeExpiry() {
    Invite invite = invite(MemberRole.MEMBER).revoke();

    assertThat(invite.status()).isEqualTo(InviteStatus.REVOKED);
    assertThat(invite.isUsableAt(Instant.now())).isFalse();
  }

  @Test
  void acceptTransitionsToAccepted() {
    Invite accepted = invite(MemberRole.MEMBER).accept();

    assertThat(accepted.status()).isEqualTo(InviteStatus.ACCEPTED);
    assertThat(accepted.isUsableAt(Instant.now())).isFalse();
  }

  @Test
  void acceptOnNonPendingInviteFails() {
    Invite revoked = invite(MemberRole.MEMBER).revoke();

    assertThatThrownBy(revoked::accept).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void inviteIsImmutableAcrossTransitions() {
    Invite original = invite(MemberRole.MEMBER);
    Invite revoked = original.revoke();

    assertThat(original.status()).isEqualTo(InviteStatus.PENDING);
    assertThat(revoked.token()).isEqualTo(original.token());
    assertThat(revoked.householdId()).isEqualTo(original.householdId());
  }
}
