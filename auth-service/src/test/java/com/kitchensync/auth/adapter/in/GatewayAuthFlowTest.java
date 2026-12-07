package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.AuthDtos.CreateHouseholdRequest;
import com.kitchensync.auth.application.AuthDtos.LoginRequest;
import com.kitchensync.auth.application.AuthDtos.LoginResponse;
import com.kitchensync.auth.application.AuthDtos.RegisterRequest;
import com.kitchensync.auth.application.JwtTokenIssuer;
import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * JWT-trust-retrofit (fase 5-slice 0, end-to-end): de GEHELE flow achter de gateway — register →
 * login (bearer) → gateway valideert en strip't de headers → service authoriseert op {@code
 * X-User-Id}/{@code X-Household-Id}/{@code X-Role} + secret. auth-service decodeert zelf GEEN RS256
 * meer (SecurityConfig zonder oauth2ResourceServer) — deze test bewaakt dat het header-pad de enige
 * auth-route is en dat bearer-headers genegeerd worden.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class GatewayAuthFlowTest {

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
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtTokenIssuer tokenIssuer;

  private UUID userId;
  private UUID householdId;

  @BeforeEach
  void setup() {
    userId =
        users
            .save(
                new User(
                    UUID.randomUUID(),
                    "gw-" + UUID.randomUUID() + "@t.be",
                    passwordEncoder.encode("welkom08!"),
                    "Gateway",
                    GlobalRole.USER))
            .id();
    Household household =
        households.save(new Household(UUID.randomUUID(), "GW-HH-" + UUID.randomUUID(), userId));
    memberships.save(new Membership(UUID.randomUUID(), userId, household.id(), MemberRole.OWNER));
    householdId = household.id();
  }

  @Test
  void headersOnlyAuthenticatesProtectedEndpoint() {
    // De gateway stuurt alleen headers (geen Authorization) — auth-service moet authoriseren.
    restTestClient
        .get()
        .uri("/auth/me")
        .header("X-User-Id", userId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isOk();
  }

  @Test
  void headersWithoutSecretAreUnauthorized() {
    // Fail-closed: geen secret → geen authenticatie uit headers (§8.50-patroon).
    restTestClient
        .get()
        .uri("/auth/me")
        .header("X-User-Id", userId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "USER")
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void wrongSecretIsUnauthorized() {
    restTestClient
        .get()
        .uri("/auth/me")
        .header("X-User-Id", userId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", "fout-secret")
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void bearerHeaderAloneIsNoLongerEnough() {
    // Na de retrofit: auth-service decodeert geen RS256 meer — een kaal bearer-token
    // (zoals de gateway het strip't) autoriseert NIET meer.
    String token = tokenIssuer.issue(users.findById(userId).orElseThrow(), membership()).value();
    restTestClient
        .get()
        .uri("/auth/me")
        .header("Authorization", "Bearer " + token)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void openEndpointsStayOpen() {
    // Register blijft open (geen identificatie bekend).
    restTestClient
        .post()
        .uri("/auth/register")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new RegisterRequest("open-" + UUID.randomUUID() + "@t.be", "welkom08!", "Open User"))
        .exchange()
        .expectStatus()
        .isCreated();
  }

  @Test
  void loginStillIssuesTokens() {
    // Sanity: login (open poort) blijft het token-tweeluik leveren.
    restTestClient
        .post()
        .uri("/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new LoginRequest(users.findById(userId).orElseThrow().email(), "welkom08!", null))
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody(LoginResponse.class)
        .returnResult()
        .getResponseBody();
  }

  @Test
  void householdCreateUsesHeaderUserId() {
    // POST /api/households met headers-only: de userId komt uit X-User-Id (geen jwt.getSubject()).
    restTestClient
        .post()
        .uri("/api/households")
        .header("X-User-Id", userId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new CreateHouseholdRequest("Nieuw HH"))
        .exchange()
        .expectStatus()
        .isCreated();
  }

  @Test
  void userOnAdminPathIs403() {
    // X-Role stuurt de ROLE_-authorities (fase 6 security-review): USER op /admin/** → 403.
    restTestClient
        .get()
        .uri("/admin/users")
        .header("X-User-Id", userId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  @Test
  void adminOnAdminPathPasses() {
    // ADMIN-claim → ROLE_ADMIN → /admin/users (AdminController): 200.
    restTestClient
        .get()
        .uri("/admin/users")
        .header("X-User-Id", userId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "ADMIN")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isOk();
  }

  private Membership membership() {
    return new Membership(UUID.randomUUID(), userId, householdId, MemberRole.OWNER);
  }
}
