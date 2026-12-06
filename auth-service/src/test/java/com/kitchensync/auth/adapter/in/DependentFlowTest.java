package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.application.AuthDtos.CreateDependentRequest;
import com.kitchensync.auth.application.AuthDtos.DependentResponse;
import com.kitchensync.auth.application.AuthDtos.UpdateDependentRequest;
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
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Fase 2d â€” dependents-endpoints (spec Â§4.1): CRUD met tenant-isolatie. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class DependentFlowTest {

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

  @org.springframework.boot.test.web.server.LocalServerPort private int port;

  @Autowired private RestTestClient restTestClient;
  @Autowired private UserRepository users;
  @Autowired private HouseholdRepository households;
  @Autowired private MembershipRepository memberships;
  @Autowired private PasswordEncoder passwordEncoder;

  private UUID householdId;
  private UUID ownerId;
  private static final ParameterizedTypeReference<List<DependentResponse>> DEPENDENT_LIST =
      new ParameterizedTypeReference<>() {};

  @BeforeEach
  void setup() {
    ownerId =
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
    householdId = household.id();
  }

  @Test
  void createAndListDependents() {
    create("Miel", 2019, List.of("noten"), List.of("pizza"));
    create("Jantje", 2021, List.of(), List.of("soep"));

    List<DependentResponse> list =
        restTestClient
            .get()
            .uri("/api/households/{id}/dependents", householdId)
            .header("X-User-Id", ownerId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", "OWNER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(DEPENDENT_LIST)
            .returnResult()
            .getResponseBody();

    assertThat(list).hasSize(2);
    assertThat(list)
        .extracting(DependentResponse::name)
        .containsExactlyInAnyOrder("Miel", "Jantje");
  }

  @Test
  void createWithoutJwtIsUnauthorized() {
    restTestClient
        .post()
        .uri("/api/households/{id}/dependents", householdId)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new CreateDependentRequest("Miel", 2019, List.of("noten"), List.of(), null))
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void createInForeignHouseholdIsForbidden() {
    Household foreign = households.save(new Household(UUID.randomUUID(), "VV", ownerId));

    restTestClient
        .post()
        .uri("/api/households/{id}/dependents", foreign.id())
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new CreateDependentRequest("Miel", 2019, List.of("noten"), List.of(), null))
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  @Test
  void updateDependentChangesProfile() {
    UUID id = create("Miel", 2019, List.of("noten"), List.of("pizza"));

    restTestClient
        .put()
        .uri("/api/households/{id}/dependents/{dependentId}", householdId, id)
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            new UpdateDependentRequest(
                "Milou", 2020, List.of("eieren"), List.of("soep"), "Allergie geactualiseerd"))
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody(DependentResponse.class)
        .returnResult()
        .getResponseBody();

    List<DependentResponse> list =
        restTestClient
            .get()
            .uri("/api/households/{id}/dependents", householdId)
            .header("X-User-Id", ownerId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", "OWNER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(DEPENDENT_LIST)
            .returnResult()
            .getResponseBody();
    assertThat(list)
        .singleElement()
        .satisfies(
            d -> {
              assertThat(d.name()).isEqualTo("Milou");
              assertThat(d.birthYear()).isEqualTo(2020);
              assertThat(d.allergens()).containsExactly("eieren");
              assertThat(d.notes()).isEqualTo("Allergie geactualiseerd");
            });
  }

  @Test
  void deleteDependentRemovesIt() {
    UUID id = create("Miel", 2019, List.of("noten"), List.of());

    restTestClient
        .delete()
        .uri("/api/households/{id}/dependents/{dependentId}", householdId, id)
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isNoContent();

    List<DependentResponse> list =
        restTestClient
            .get()
            .uri("/api/households/{id}/dependents", householdId)
            .header("X-User-Id", ownerId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", "OWNER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody(DEPENDENT_LIST)
            .returnResult()
            .getResponseBody();
    assertThat(list).isEmpty();
  }

  @Test
  void updateUnknownDependentIsNotFound() {
    restTestClient
        .put()
        .uri("/api/households/{id}/dependents/{dependentId}", householdId, UUID.randomUUID())
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new UpdateDependentRequest("X", 2020, List.of(), List.of(), null))
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // ---------- helpers ----------

  private UUID create(
      String name, Integer birthYear, List<String> allergens, List<String> preferences) {
    return restTestClient
        .post()
        .uri("/api/households/{id}/dependents", householdId)
        .header("X-User-Id", ownerId.toString())
        .header("X-Household-Id", householdId.toString())
        .header("X-Role", "OWNER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new CreateDependentRequest(name, birthYear, allergens, preferences, null))
        .exchange()
        .expectStatus()
        .isCreated()
        .expectBody(DependentResponse.class)
        .returnResult()
        .getResponseBody()
        .id();
  }
}
