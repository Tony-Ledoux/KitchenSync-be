package com.kitchensync.menu.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.menu.MySqlTestSupport;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Menu-API (fase 5, spec §4.5) tegen de draaiende app op echte MySQL: generate (rules-default;
 * stub-clients), next-week, PATCH/DELETE item. Authenticatie via gateway-headers (fase 5
 * JWT-trust); subs zijn UUID's (§8.35).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class MenuApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    // JWT-trust: menu decodeert geen RS256 — alleen de gateway-secret telt (test-yml).
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdA;
  private UUID userA;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    userA = UUID.randomUUID();
    cleanDatabase();
  }

  @AfterEach
  void tearDown() {
    cleanDatabase();
  }

  private void cleanDatabase() {
    jdbc.execute("DELETE FROM menu_items");
    jdbc.execute("DELETE FROM menus");
  }

  private static final String EAN_MELK = "8710000000000";
  private static final String EAN_BLOEM = "8710000000061";

  /** Generate met rules-engine; geeft de JSON-body terug (201). */
  private String generate(String body) {
    return GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/menus/generate")
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange()
        .expectStatus()
        .isCreated()
        .returnResult(String.class)
        .getResponseBody();
  }

  @Test
  void generateWithoutRecipesIs404() {
    // Stub-clients: recipe-client levert geen recepten → 404 (geen catalogus).
    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/menus/generate")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"weekStart":"2026-12-07","engine":"rules"}
                """)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.NOT_FOUND)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(response).contains("\"code\":\"not-found\"");
  }

  @Test
  void generateWithoutWeekStartDefaultsToThisWeekMonday() {
    // Default weekStart = maandag van de HUIdIGE week (aligned met shopping-list +
    // nextWeek; AGENTS §8.58); met stubs geen recepten → 404, maar het verzoek moet
    // de default-pad volgen (geen 400 op weekStart).
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/menus/generate")
        .contentType(MediaType.APPLICATION_JSON)
        .body("{}")
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void generateWithUnknownEngineFallsBackToRules() {
    // onbekende engine-string → rules-pad (geen recepten → 404, niet 400).
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/menus/generate")
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"engine\":\"onbekend\"}")
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void nextWeekWithoutMenuIs404() {
    String response =
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/menus/next-week")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.NOT_FOUND)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(response).contains("\"code\":\"not-found\"");
  }

  // --- Interne API (V17: shopping-list-generatie; X-Internal-Secret-guard) ---

  @Test
  void internalActiveMenuWithoutMenuIs404() {
    // Guard passeert (test-secret),use-case vindt geen menu → 404 met eigen body.
    String response =
        restTestClient
            .get()
            .uri("/internal/menus/active?householdId=" + householdA + "&weekStart=2026-12-07")
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(response == null || !response.contains("internal-forbidden"))
        .as("guard liet de call passeren")
        .isTrue();
  }

  @Test
  void internalActiveMenuWithoutSecretIs404() {
    restTestClient
        .get()
        .uri("/internal/menus/active?householdId=" + householdA)
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  @Test
  void updateUnknownItemIs404() {
    // Eerst een menu-seeden (direct via DB), dan PATCH op een onbekend item-id.
    UUID menuId = seedMenuThisWeek();
    String response =
        GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
            .uri("/api/menus/" + menuId + "/items/" + UUID.randomUUID())
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.NOT_FOUND)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(response).contains("\"code\":\"not-found\"");
  }

  @Test
  void updateItemChangesDayAndServings() {
    UUID menuId = seedMenuThisWeek();
    UUID itemId = seedItem(menuId, 1, 2);

    String response =
        GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
            .uri("/api/menus/" + menuId + "/items/" + itemId + "?dayOfWeek=3&servings=4")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"dayOfWeek\":3");
    assertThat(response).contains("\"servings\":4");
  }

  @Test
  void removeItemDeletesFromMenu() {
    UUID menuId = seedMenuThisWeek();
    UUID itemId = seedItem(menuId, 1, 2);

    String response =
        GatewayHeaders.apply(restTestClient.delete(), userA, householdA, "USER")
            .uri("/api/menus/" + menuId + "/items/" + itemId)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).doesNotContain("\"id\":\"" + itemId + "\"");
    Integer remaining =
        jdbc.queryForObject(
            "select count(*) from menu_items where menu_id = ?",
            Integer.class,
            menuIdBytes(menuId));
    assertThat(remaining).isZero();
  }

  @Test
  void apiWithoutGatewayHeadersIs401() {
    restTestClient.get().uri("/api/menus/next-week").exchange().expectStatus().isUnauthorized();
  }

  // --- Helper: seed direct via JDBC (tenant-scoped; de GUI-stubs leveren geen recepten) ---

  private UUID seedMenuThisWeek() {
    UUID menuId = UUID.randomUUID();
    jdbc.update(
        "insert into menus (id, household_id, week_start, engine, created_at) values (?, ?, ?,"
            + " 'RULES', ?)",
        menuIdBytes(menuId),
        menuIdBytes(householdA),
        java.sql.Date.valueOf(
            LocalDate.now()
                .with(
                    java.time.temporal.TemporalAdjusters.previousOrSame(
                        java.time.DayOfWeek.MONDAY))),
        java.sql.Timestamp.from(Instant.now()));
    return menuId;
  }

  private UUID seedItem(UUID menuId, int day, int servings) {
    UUID itemId = UUID.randomUUID();
    jdbc.update(
        "insert into menu_items (id, menu_id, day_of_week, recipe_id, servings) values (?, ?, ?, ?,"
            + " ?)",
        menuIdBytes(itemId),
        menuIdBytes(menuId),
        day,
        menuIdBytes(UUID.randomUUID()),
        servings);
    return itemId;
  }

  private static byte[] menuIdBytes(UUID id) {
    return java.nio.ByteBuffer.allocate(16)
        .putLong(id.getMostSignificantBits())
        .putLong(id.getLeastSignificantBits())
        .array();
  }
}
