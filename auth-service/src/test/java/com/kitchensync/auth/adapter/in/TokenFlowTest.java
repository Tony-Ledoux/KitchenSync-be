package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.application.AuthDtos.LoginRequest;
import com.kitchensync.auth.application.AuthDtos.LoginResponse;
import com.kitchensync.auth.application.AuthDtos.RefreshRequest;
import com.kitchensync.auth.application.JwtTokenIssuer;
import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.RefreshToken;
import com.kitchensync.auth.domain.RefreshTokenRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Fase 2f' — token-tweeluik (spec §4.1.1): login geeft access (15m) + refresh (30d, hash-in-DB);
 * refresh roteert single-use; logout revoket alles; hergebruik van een geroteerde token faalt.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class TokenFlowTest {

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

  @Autowired private RestTestClient restTestClient;
  @Autowired private UserRepository users;
  @Autowired private HouseholdRepository households;
  @Autowired private MembershipRepository memberships;
  @Autowired private RefreshTokenRepository refreshTokens;
  @Autowired private JwtTokenIssuer tokenIssuer;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JdbcTemplate jdbc;

  private UUID userId;
  private UUID householdId;
  private String email;

  @BeforeEach
  void setup() {
    email = "tokens-" + UUID.randomUUID() + "@t.be";
    userId =
        users
            .save(
                new User(
                    UUID.randomUUID(),
                    email,
                    passwordEncoder.encode("welkom08!"),
                    "Token",
                    GlobalRole.USER))
            .id();
    Household household =
        households.save(new Household(UUID.randomUUID(), "HH-" + UUID.randomUUID(), userId));
    memberships.save(new Membership(UUID.randomUUID(), userId, household.id(), MemberRole.OWNER));
    householdId = household.id();
  }

  private LoginResponse login() {
    return restTestClient
        .post()
        .uri("/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new LoginRequest(email, "welkom08!", null))
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody(LoginResponse.class)
        .returnResult()
        .getResponseBody();
  }

  private LoginResponse refresh(String refreshToken) {
    return restTestClient
        .post()
        .uri("/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest(refreshToken))
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody(LoginResponse.class)
        .returnResult()
        .getResponseBody();
  }

  // ---------- login levert het tweeluik ----------

  @Test
  void loginIssuesAccessAndRefreshToken() {
    LoginResponse response = login();

    assertThat(response.accessToken()).isNotBlank();
    assertThat(response.refreshToken()).isNotBlank();
    assertThat(response.refreshToken()).isNotEqualTo(response.accessToken());
    // Access-TTL 15 min (spec §4.1.1): expiresInSeconds ≈ 900.
    assertThat(response.expiresInSeconds()).isBetween(890L, 901L);
  }

  @Test
  void databaseStoresOnlyTheHashNotThePlaintextToken() {
    LoginResponse response = login();

    // De plaintext mag nergens in de refresh_tokens-tabel staan.
    Integer plaintextHits =
        jdbc.queryForObject(
            "select count(*) from refresh_tokens where token_hash = ?",
            Integer.class,
            response.refreshToken());
    assertThat(plaintextHits).isZero();
    // De SHA-256-hash (hex, 64 tekens) wél.
    Integer hashHits =
        jdbc.queryForObject(
            "select count(*) from refresh_tokens where token_hash = ?",
            Integer.class,
            com.kitchensync.auth.application.RefreshTokens.sha256(response.refreshToken()));
    assertThat(hashHits).isEqualTo(1);
  }

  // ---------- refresh: rotatie single-use ----------

  @Test
  void refreshRotatesToNewPair() {
    LoginResponse first = login();

    LoginResponse second = refresh(first.refreshToken());

    assertThat(second.accessToken()).isNotBlank();
    assertThat(second.refreshToken()).isNotBlank();
    assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
    assertThat(second.householdId()).isEqualTo(householdId);
  }

  @Test
  void replayOfRotatedTokenIsRejected() {
    LoginResponse first = login();
    refresh(first.refreshToken());

    restTestClient
        .post()
        .uri("/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest(first.refreshToken()))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void refreshWithUnknownTokenIsUnauthorized() {
    restTestClient
        .post()
        .uri("/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest("onbekend-token"))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void refreshAfterMemberRemovalIsUnauthorized() {
    LoginResponse session = login();

    // Lid verwijderd uit het huishouden (direct via domein-repository).
    memberships.deleteByUserIdAndHouseholdId(userId, householdId);

    restTestClient
        .post()
        .uri("/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest(session.refreshToken()))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void expiredRefreshTokenIsRejected() {
    LoginResponse session = login();
    jdbc.update("update refresh_tokens set expires_at = now() - interval '1 day'");

    restTestClient
        .post()
        .uri("/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest(session.refreshToken()))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  // ---------- logout ----------

  @Test
  void logoutRevokesAllSessionsOfUserAndHousehold() {
    LoginResponse session1 = login();
    LoginResponse session2 = login();

    restTestClient
        .post()
        .uri("/auth/logout")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest(session1.refreshToken()))
        .exchange()
        .expectStatus()
        .isNoContent();

    // Beide sessies (zelfde user+hh) zijn ongeldig.
    for (LoginResponse session : new LoginResponse[] {session1, session2}) {
      restTestClient
          .post()
          .uri("/auth/refresh")
          .contentType(MediaType.APPLICATION_JSON)
          .body(new RefreshRequest(session.refreshToken()))
          .exchange()
          .expectStatus()
          .isUnauthorized();
    }
  }

  @Test
  void leaveHouseholdRevokesActiveRefreshTokens() {
    LoginResponse session = login();

    assertThat(refreshTokens.findActiveByUserIdAndHouseholdId(userId, householdId)).hasSize(1);

    // Zelf het huishouden verlaten via de API (use-case revokeAll, spec §4.1.1).
    restTestClient
        .delete()
        .uri("/api/households/{id}/members/me", householdId)
        .header(
            HttpHeaders.AUTHORIZATION,
            "Bearer "
                + tokenIssuer
                    .issue(
                        users.findById(userId).orElseThrow(),
                        new Membership(UUID.randomUUID(), userId, householdId, MemberRole.OWNER))
                    .value())
        .exchange()
        .expectStatus()
        .isNoContent();

    assertThat(refreshTokens.findActiveByUserIdAndHouseholdId(userId, householdId)).isEmpty();
    restTestClient
        .post()
        .uri("/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RefreshRequest(session.refreshToken()))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void refreshTokensAreBoundToTheirHousehold() {
    // Tweede huishouden, zelfde user: inloggen op hh A levert een token bound aan hh A.
    Household second = households.save(new Household(UUID.randomUUID(), "Tweede", userId));
    memberships.save(new Membership(UUID.randomUUID(), userId, second.id(), MemberRole.MEMBER));

    LoginResponse session =
        restTestClient
            .post()
            .uri("/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .body(new LoginRequest(email, "welkom08!", householdId))
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(LoginResponse.class)
            .returnResult()
            .getResponseBody();

    LoginResponse rotated = refresh(session.refreshToken());

    assertThat(rotated.householdId()).isEqualTo(householdId);
    assertThat(rotated.householdId()).isNotEqualTo(second.id());
  }

  @Test
  void refreshTokenUsabilityFollowsDomainRules() {
    login();
    RefreshToken stored =
        refreshTokens.findActiveByUserIdAndHouseholdId(userId, householdId).get(0);
    assertThat(stored.isUsableAt(java.time.Instant.now())).isTrue();
    assertThat(stored.householdId()).isEqualTo(householdId);
    assertThat(stored.userId()).isEqualTo(userId);
    assertThat(stored.tokenHash()).hasSize(64); // SHA-256 hex
  }
}
