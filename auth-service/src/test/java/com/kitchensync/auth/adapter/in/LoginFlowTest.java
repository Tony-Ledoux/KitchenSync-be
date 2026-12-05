package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.application.AuthDtos.HouseholdSummary;
import com.kitchensync.auth.application.AuthDtos.LoginRequest;
import com.kitchensync.auth.application.AuthDtos.LoginResponse;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

/**
 * Fase 2f — POST /auth/login met huishouden-selectie (spec §4.1): single-hh logt direct in;
 * multi-hh zonder selectie krijgt 409 + de huishouden-lijst; met householdId kiest de client. Login
 * is een open poort (geen JWT, spec §4.7).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class LoginFlowTest {

  /** Afspiegeling van het 409-probleem met meegestuurde huishouden-lijst. */
  record SelectionProblem(String code, List<HouseholdSummary> households) {}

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
  @Autowired private ObjectMapper objectMapper;

  private UUID userId;

  @BeforeEach
  void setup() {
    userId =
        users
            .save(
                new User(
                    UUID.randomUUID(),
                    "login-" + UUID.randomUUID() + "@t.be",
                    passwordEncoder.encode("welkom08!"),
                    "Login Tester",
                    GlobalRole.USER))
            .id();
  }

  private UUID createHousehold(String name, MemberRole role) {
    Household household =
        households.save(new Household(UUID.randomUUID(), name + "-" + UUID.randomUUID(), userId));
    memberships.save(new Membership(UUID.randomUUID(), userId, household.id(), role));
    return household.id();
  }

  private LoginResponse login(LoginRequest request) {
    return restTestClient
        .post()
        .uri("/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .body(request)
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody(LoginResponse.class)
        .returnResult()
        .getResponseBody();
  }

  // ---------- single huishouden ----------

  @Test
  void singleHouseholdUserLogsInDirectly() {
    UUID hhId = createHousehold("Alleen", MemberRole.OWNER);

    LoginResponse response = login(new LoginRequest(emailOf(userId), "welkom08!", null));

    assertThat(response).isNotNull();
    assertThat(response.accessToken()).isNotBlank();
    assertThat(response.householdId()).isEqualTo(hhId);
    assertThat(response.householdName()).startsWith("Alleen-");
    assertThat(response.role()).isEqualTo(MemberRole.OWNER.name());
  }

  // ---------- multi huishouden ----------

  @Test
  void multiHouseholdWithoutSelectionGetsConflictWithList() {
    UUID hhA = createHousehold("A", MemberRole.OWNER);
    UUID hhB = createHousehold("B", MemberRole.MEMBER);

    String body =
        restTestClient
            .post()
            .uri("/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .body(new LoginRequest(emailOf(userId), "welkom08!", null))
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.CONFLICT)
            .expectBody(String.class)
            .returnResult()
            .getResponseBody();

    assertThat(body).isNotNull();
    SelectionProblem problem = objectMapper.readValue(body, SelectionProblem.class);
    assertThat(problem.code()).isEqualTo("HOUSEHOLD_SELECTION_REQUIRED");
    assertThat(problem.households())
        .extracting(HouseholdSummary::id)
        .containsExactlyInAnyOrder(hhA, hhB);
  }

  @Test
  void multiHouseholdWithSelectionLogsIntoChosenHousehold() {
    UUID hhA = createHousehold("A", MemberRole.OWNER);
    createHousehold("B", MemberRole.MEMBER);

    LoginResponse response = login(new LoginRequest(emailOf(userId), "welkom08!", hhA));

    assertThat(response.accessToken()).isNotBlank();
    assertThat(response.householdId()).isEqualTo(hhA);
    assertThat(response.role()).isEqualTo(MemberRole.OWNER.name());
  }

  @Test
  void selectingForeignHouseholdIsForbidden() {
    createHousehold("A", MemberRole.OWNER);
    Household foreign = households.save(new Household(UUID.randomUUID(), "Vreemd", userId));

    restTestClient
        .post()
        .uri("/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new LoginRequest(emailOf(userId), "welkom08!", foreign.id()))
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  // ---------- foutgevallen ----------

  @Test
  void wrongPasswordIsUnauthorized() {
    createHousehold("A", MemberRole.OWNER);

    restTestClient
        .post()
        .uri("/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new LoginRequest(emailOf(userId), "fout-wachtwoord!", null))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void unknownEmailIsUnauthorized() {
    restTestClient
        .post()
        .uri("/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new LoginRequest("onbekend@t.be", "welkom08!", null))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void userWithoutHouseholdGetsTokenWithoutHouseholdClaim() {
    // Bootstrap-flow: verse user logt in met een token (geen hh-claim) zodat die
    // zijn eerste huishouden kan aanmaken — POST /api/households vereist JWT.
    LoginResponse response = login(new LoginRequest(emailOf(userId), "welkom08!", null));

    assertThat(response.accessToken()).isNotBlank();
    assertThat(response.refreshToken()).isNull();
    assertThat(response.householdId()).isNull();
    assertThat(response.role()).isEqualTo(GlobalRole.USER.name());
  }

  private String emailOf(UUID id) {
    return users.findById(id).orElseThrow().email();
  }
}
