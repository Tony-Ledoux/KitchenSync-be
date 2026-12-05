package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.application.AuthDtos.MemberPreferencesResponse;
import com.kitchensync.auth.application.AuthDtos.UpsertMemberPreferencesRequest;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Fase 2e — member-preferences (spec §4.1): eigen profiel per lid, upsert via PUT. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class PreferencesFlowTest {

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

  @LocalServerPort private int port;

  @Autowired private RestTestClient restTestClient;
  @Autowired private UserRepository users;
  @Autowired private HouseholdRepository households;
  @Autowired private MembershipRepository memberships;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private com.kitchensync.auth.application.JwtTokenIssuer tokenIssuer;

  private UUID householdId;
  private UUID ownerId;
  private UUID memberId;

  @BeforeEach
  void setup() {
    ownerId = createUser("Eigenaar");
    memberId = createUser("Lid");
    Household household =
        households.save(new Household(UUID.randomUUID(), "HH-" + UUID.randomUUID(), ownerId));
    memberships.save(new Membership(UUID.randomUUID(), ownerId, household.id(), MemberRole.OWNER));
    memberships.save(
        new Membership(UUID.randomUUID(), memberId, household.id(), MemberRole.MEMBER));
    householdId = household.id();
  }

  private UUID createUser(String displayName) {
    return users
        .save(
            new User(
                UUID.randomUUID(),
                "u-" + UUID.randomUUID() + "@t.be",
                passwordEncoder.encode("welkom08!"),
                displayName,
                GlobalRole.USER))
        .id();
  }

  private String bearer(UUID userId, UUID hhId, MemberRole role) {
    User user = users.findById(userId).orElseThrow();
    return "Bearer "
        + tokenIssuer.issue(user, new Membership(UUID.randomUUID(), userId, hhId, role)).value();
  }

  @Test
  void getPreferencesBeforeUpsertIsEmpty() {
    MemberPreferencesResponse response =
        restTestClient
            .get()
            .uri("/api/households/{id}/preferences", householdId)
            .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(MemberPreferencesResponse.class)
            .returnResult()
            .getResponseBody();

    assertThat(response).isNotNull();
    assertThat(response.allergens()).isEmpty();
    assertThat(response.preferences()).isEmpty();
    assertThat(response.dislikes()).isEmpty();
    assertThat(response.userId()).isEqualTo(memberId);
  }

  @Test
  void upsertThenGetRoundTrips() {
    UpsertMemberPreferencesRequest upsert =
        new UpsertMemberPreferencesRequest(
            List.of("noten", "pinda"), List.of("pizza", "soep"), List.of("prei"));

    MemberPreferencesResponse saved =
        restTestClient
            .put()
            .uri("/api/households/{id}/preferences", householdId)
            .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
            .contentType(MediaType.APPLICATION_JSON)
            .body(upsert)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(MemberPreferencesResponse.class)
            .returnResult()
            .getResponseBody();

    assertThat(saved).isNotNull();
    assertThat(saved.userId()).isEqualTo(memberId);
    assertThat(saved.allergens()).containsExactly("noten", "pinda");
    assertThat(saved.preferences()).containsExactly("pizza", "soep");
    assertThat(saved.dislikes()).containsExactly("prei");

    MemberPreferencesResponse loaded =
        restTestClient
            .get()
            .uri("/api/households/{id}/preferences", householdId)
            .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(MemberPreferencesResponse.class)
            .returnResult()
            .getResponseBody();

    assertThat(loaded).isNotNull();
    assertThat(loaded.allergens()).containsExactly("noten", "pinda");
  }

  @Test
  void upsertTwiceOverwritesInsteadOfDuplicating() {
    restTestClient
        .put()
        .uri("/api/households/{id}/preferences", householdId)
        .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
        .contentType(MediaType.APPLICATION_JSON)
        .body(new UpsertMemberPreferencesRequest(List.of("noten"), List.of(), List.of()))
        .exchange()
        .expectStatus()
        .isOk();

    MemberPreferencesResponse updated =
        restTestClient
            .put()
            .uri("/api/households/{id}/preferences", householdId)
            .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
            .contentType(MediaType.APPLICATION_JSON)
            .body(new UpsertMemberPreferencesRequest(List.of("eieren"), List.of("soep"), List.of()))
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(MemberPreferencesResponse.class)
            .returnResult()
            .getResponseBody();

    assertThat(updated).isNotNull();
    assertThat(updated.allergens()).containsExactly("eieren");
    assertThat(updated.preferences()).containsExactly("soep");
  }

  @Test
  void preferencesArePerUserNotShared() {
    restTestClient
        .put()
        .uri("/api/households/{id}/preferences", householdId)
        .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
        .contentType(MediaType.APPLICATION_JSON)
        .body(new UpsertMemberPreferencesRequest(List.of("noten"), List.of(), List.of()))
        .exchange()
        .expectStatus()
        .isOk();

    MemberPreferencesResponse ownerView =
        restTestClient
            .get()
            .uri("/api/households/{id}/preferences", householdId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerId, householdId, MemberRole.OWNER))
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(MemberPreferencesResponse.class)
            .returnResult()
            .getResponseBody();

    assertThat(ownerView).isNotNull();
    assertThat(ownerView.userId()).isEqualTo(ownerId);
    assertThat(ownerView.allergens()).isEmpty();
  }

  @Test
  void getPreferencesWithoutJwtIsUnauthorized() {
    restTestClient
        .get()
        .uri("/api/households/{id}/preferences", householdId)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void preferencesForForeignHouseholdAreForbidden() {
    Household foreign = households.save(new Household(UUID.randomUUID(), "VV", ownerId));

    restTestClient
        .get()
        .uri("/api/households/{id}/preferences", foreign.id())
        .header(HttpHeaders.AUTHORIZATION, bearer(memberId, householdId, MemberRole.MEMBER))
        .exchange()
        .expectStatus()
        .isForbidden();
  }
}
