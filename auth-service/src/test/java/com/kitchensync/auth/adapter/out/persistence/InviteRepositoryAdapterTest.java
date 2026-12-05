package com.kitchensync.auth.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.Invite;
import com.kitchensync.auth.domain.InviteRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Integratietest voor invite-persistentie op echte PostgreSQL (Testcontainers). Bewijst: roundtrip,
 * tenant-isolatie (findPending alleen eigen huishouden) en status-overgangen.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class InviteRepositoryAdapterTest {

  @SuppressWarnings("resource")
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired private InviteRepository invites;
  @Autowired private HouseholdRepository households;
  @Autowired private UserRepository users;

  private UUID householdA;
  private UUID householdB;
  private UUID creator;

  @BeforeEach
  void seedHouseholds() {
    creator =
        users
            .save(
                new User(
                    UUID.randomUUID(),
                    "u-" + UUID.randomUUID() + "@t.be",
                    "hash",
                    "Tester",
                    GlobalRole.USER))
            .id();
    householdA = createHousehold();
    householdB = createHousehold();
  }

  private UUID createHousehold() {
    return households
        .save(new Household(UUID.randomUUID(), "HH-" + UUID.randomUUID(), creator))
        .id();
  }

  @Test
  void inviteRoundTripsThroughDatabase() {
    Invite invite = invites.save(inviteFor(householdA, "mei@voorbeeld.be"));

    Invite loaded = invites.findByToken(invite.token()).orElseThrow();
    assertThat(loaded.householdId()).isEqualTo(householdA);
    assertThat(loaded.email()).isEqualTo("mei@voorbeeld.be");
    assertThat(loaded.role()).isEqualTo(MemberRole.MEMBER);
    assertThat(loaded.status()).isEqualTo(com.kitchensync.auth.domain.InviteStatus.PENDING);
    assertThat(loaded.createdBy()).isEqualTo(creator);
    assertThat(loaded.expiresAt()).isEqualTo(invite.expiresAt());
  }

  @Test
  void pendingListOnlyContainsOwnHousehold() {
    invites.save(inviteFor(householdA, "a@voorbeeld.be"));
    invites.save(inviteFor(householdB, "b@voorbeeld.be"));

    assertThat(invites.findPendingByHouseholdId(householdA))
        .singleElement()
        .extracting(Invite::email)
        .isEqualTo("a@voorbeeld.be");
    assertThat(invites.findPendingByHouseholdId(householdB))
        .singleElement()
        .extracting(Invite::email)
        .isEqualTo("b@voorbeeld.be");
  }

  @Test
  void statusChangePersists() {
    Invite invite = invites.save(inviteFor(householdA, "mei@voorbeeld.be"));

    invites.save(invite.revoke());

    assertThat(invites.findByToken(invite.token()).orElseThrow().status())
        .isEqualTo(com.kitchensync.auth.domain.InviteStatus.REVOKED);
  }

  @Test
  void findPendingByHouseholdIdHasNoLeakAcrossHouseholds() {
    invites.save(inviteFor(householdB, "b@voorbeeld.be"));

    assertThat(invites.findPendingByHouseholdId(householdA)).isEmpty();
  }

  private Invite inviteFor(UUID householdId, String email) {
    return Invite.issue(
        UUID.randomUUID().toString(), householdId, email, MemberRole.MEMBER, creator);
  }
}
