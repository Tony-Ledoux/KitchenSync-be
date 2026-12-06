package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.kitchensync.auth.application.AuthDtos.AcceptInviteRequest;
import com.kitchensync.auth.application.AuthDtos.CreateInviteRequest;
import com.kitchensync.auth.application.AuthDtos.InviteResponse;
import com.kitchensync.auth.application.AuthDtos.LoginResponse;
import com.kitchensync.auth.application.InviteMailer;
import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Fase 2c â€” invite-flow endpoints (spec Â§4.1): list, revoke, accept. End-to-end over HTTP met
 * echte PostgreSQL (Testcontainers) + echte JWT's van de eigen issuer. De mailer is gestubd (geen
 * logging-ruis in tests).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class InviteFlowTest {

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

  /** Stubt de mailer: de test wil de persistence-pad, niet de log-output. */
  @TestConfiguration
  static class MailerStub {
    @Bean
    @Primary
    InviteMailer stubbedInviteMailer() {
      return mock(InviteMailer.class);
    }
  }

  @LocalServerPort private int port;

  @Autowired private RestTestClient restTestClient;
  @Autowired private UserRepository users;
  @Autowired private HouseholdRepository households;
  @Autowired private MembershipRepository memberships;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdId;
  private UUID ownerId;

  @BeforeEach
  void setup() {
    // Verse user per test: de test-DB deelt de context, dus isolatie via unieke emails.
    UUID ownerId =
        users
            .save(
                new User(
                    UUID.randomUUID(),
                    "owner-" + UUID.randomUUID() + "@t.be",
                    passwordEncoder.encode("welkom08!"),
                    "Eigenaar",
                    GlobalRole.USER))
            .id();
    Household household =
        households.save(new Household(UUID.randomUUID(), "HH-" + UUID.randomUUID(), ownerId));
    memberships.save(new Membership(UUID.randomUUID(), ownerId, household.id(), MemberRole.OWNER));
    this.ownerId = ownerId;
    this.householdId = household.id();
  }

  // ---------- GET /api/households/{id}/invites ----------

  private static final ParameterizedTypeReference<List<InviteResponse>> INVITE_LIST =
      new ParameterizedTypeReference<>() {};

  @Test
  void listInvitesReturnsOnlyPendingForOwnHousehold() {
    createInvite("mei@voorbeeld.be");
    createInvite("piet@voorbeeld.be");

    List<InviteResponse> list =
        restTestClient
            .get()
            .uri("/api/households/{id}/invites", householdId)
            .header("X-User-Id", ownerId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", "OWNER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(INVITE_LIST)
            .returnResult()
            .getResponseBody();

    assertThat(list).hasSize(2);
    assertThat(list)
        .extracting(InviteResponse::email)
        .containsExactlyInAnyOrder("mei@voorbeeld.be", "piet@voorbeeld.be");
    assertThat(list).allSatisfy(i -> assertThat(i.role()).isEqualTo(MemberRole.MEMBER.name()));
  }

  @Test
  void listInvitesWithoutJwtIsUnauthorized() {
    restTestClient
        .get()
        .uri("/api/households/{id}/invites", householdId)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void listInvitesForForeignHouseholdIsForbidden() {
    // Tweede huishouden, geen lidmaatschap van de aanvrager.
    Household foreign = households.save(new Household(UUID.randomUUID(), "VV", ownerId));

    restTestClient
        .get()
        .uri("/api/households/{id}/invites", foreign.id())
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  // ---------- DELETE /api/households/{id}/invites/{token} ----------

  @Test
  void revokeInviteRemovesItFromPendingList() {
    InviteResponse invite = createInvite("mei@voorbeeld.be");

    restTestClient
        .delete()
        .uri("/api/households/{id}/invites/{token}", householdId, invite.token())
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isNoContent();

    List<InviteResponse> list =
        restTestClient
            .get()
            .uri("/api/households/{id}/invites", householdId)
            .header("X-User-Id", ownerId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", "OWNER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(INVITE_LIST)
            .returnResult()
            .getResponseBody();
    assertThat(list).isEmpty();
  }

  @Test
  void revokeUnknownTokenIsNotFound() {
    restTestClient
        .delete()
        .uri("/api/households/{id}/invites/{token}", householdId, UUID.randomUUID())
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // ---------- POST /invites/accept ----------

  @Test
  void existingUserAcceptingInviteBecomesMember() {
    InviteResponse invite = createInvite("nieuwelid@voorbeeld.be");

    // Nieuwe user met exact het uitnodigings-email.
    User newbie =
        users.save(
            new User(
                UUID.randomUUID(),
                "nieuwelid@voorbeeld.be",
                passwordEncoder.encode("welkom08!"),
                "Nieuw Lid",
                GlobalRole.USER));

    AcceptInviteRequest request =
        new AcceptInviteRequest(invite.token(), "nieuwelid@voorbeeld.be", "welkom08!", "Nieuw Lid");

    LoginResponse response =
        restTestClient
            .post()
            .uri("/invites/accept")
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(LoginResponse.class)
            .returnResult()
            .getResponseBody();

    assertThat(response).isNotNull();
    assertThat(response.householdId()).isEqualTo(householdId);
    assertThat(response.role()).isEqualTo(MemberRole.MEMBER.name());
    assertThat(response.accessToken()).isNotBlank();
    assertThat(memberships.existsByUserIdAndHouseholdId(newbie.id(), householdId)).isTrue();
  }

  @Test
  void newEmailAcceptingInviteRegistersThenBecomesMember() {
    InviteResponse invite = createInvite("versgeluk@voorbeeld.be");

    AcceptInviteRequest request =
        new AcceptInviteRequest(
            invite.token(), "versgeluk@voorbeeld.be", "welkom08!", "Vers Geluk");

    restTestClient
        .post()
        .uri("/invites/accept")
        .contentType(MediaType.APPLICATION_JSON)
        .body(request)
        .exchange()
        .expectStatus()
        .isOk();

    User created = users.findByEmail("versgeluk@voorbeeld.be").orElseThrow();
    assertThat(memberships.existsByUserIdAndHouseholdId(created.id(), householdId)).isTrue();
  }

  @Test
  void acceptWithExpiredTokenIsRejected() {
    InviteResponse invite = createInvite("mei@voorbeeld.be");
    // Token handmatig verlopen laten: expireAt is in het verleden.
    expireToken(invite.token());

    restTestClient
        .post()
        .uri("/invites/accept")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new AcceptInviteRequest(invite.token(), "mei@voorbeeld.be", "welkom08!", "Mei"))
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void acceptTwiceWithSameTokenIsRejected() {
    InviteResponse invite = createInvite("dubbel@voorbeeld.be");
    acceptOk(invite, "dubbel@voorbeeld.be");

    restTestClient
        .post()
        .uri("/invites/accept")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new AcceptInviteRequest(invite.token(), "dubbel@voorbeeld.be", "welkom08!", "Dubbel"))
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.CONFLICT);
  }

  // ---------- helpers ----------

  private InviteResponse createInvite(String email) {
    return restTestClient
        .post()
        .uri("/api/households/{id}/invites", householdId)
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new CreateInviteRequest(email))
        .exchange()
        .expectStatus()
        .isCreated()
        .expectBody(InviteResponse.class)
        .returnResult()
        .getResponseBody();
  }

  private void acceptOk(InviteResponse invite, String email) {
    restTestClient
        .post()
        .uri("/invites/accept")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new AcceptInviteRequest(invite.token(), email, "welkom08!", "Lid"))
        .exchange()
        .expectStatus()
        .isOk();
  }

  /** Zet expires_at van Ã©Ã©n invite in het verleden (direct via JDBC â€” test-hulp). */
  private void expireToken(String token) {
    jdbc.update("update invites set expires_at = now() - interval '1 day' where token = ?", token);
  }
}
