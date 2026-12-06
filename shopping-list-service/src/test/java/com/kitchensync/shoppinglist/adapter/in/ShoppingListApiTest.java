package com.kitchensync.shoppinglist.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.shoppinglist.PostgresTestSupport;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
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
 * Shopping-list-API (fase 5, spec §4.6) tegen de draaiende app op echte PostgreSQL: generate
 * (stub-clients: geen menu → 409), handmatig item, afvinken, tenant-isolatie + security.
 * Authenticatie via gateway-headers (fase 5 JWT-trust).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class ShoppingListApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    PostgresTestSupport.registerDatasourceProperties(registry);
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
    jdbc.execute("DELETE FROM list_items");
    jdbc.execute("DELETE FROM shopping_lists");
  }

  private UUID seedList() {
    UUID listId = UUID.randomUUID();
    jdbc.update(
        "insert into shopping_lists (id, household_id, week_start, status, created_at) values (?,"
            + " ?, ?, 'ACTIVE', now())",
        listId,
        householdA,
        java.sql.Date.valueOf(
            LocalDate.now().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))));
    return listId;
  }

  @Test
  void generateWithoutMenuIs409() {
    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/shopping-lists/generate")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.CONFLICT)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(response).contains("\"code\":\"no-menu-for-week\"");
  }

  @Test
  void addItemPersistsManualItem() {
    UUID listId = seedList();

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/shopping-lists/" + listId + "/items")
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"name\":\"Melk\",\"quantity\":2,\"unit\":\"liter\"}")
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Melk\"");
    assertThat(response).contains("\"source\":\"MANUAL\"");
    Integer count =
        jdbc.queryForObject(
            "select count(*) from list_items where list_id = ?", Integer.class, listId);
    assertThat(count).isEqualTo(1);
  }

  @Test
  void checkOffItemUpdatesState() {
    UUID listId = seedList();
    UUID itemId = seedItem(listId, "Melk");

    String response =
        GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
            .uri("/api/shopping-lists/" + listId + "/items/" + itemId)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"checkedOff\":true}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"checkedOff\":true");
  }

  @Test
  void removeItemDeletesIt() {
    UUID listId = seedList();
    UUID itemId = seedItem(listId, "Brood");

    GatewayHeaders.apply(restTestClient.delete(), userA, householdA, "USER")
        .uri("/api/shopping-lists/" + listId + "/items/" + itemId)
        .exchange()
        .expectStatus()
        .isOk();

    Integer count =
        jdbc.queryForObject(
            "select count(*) from list_items where list_id = ?", Integer.class, listId);
    assertThat(count).isZero();
  }

  @Test
  void unknownListIs404() {
    GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  @Test
  void foreignHouseholdListIs404() {
    UUID listId = seedList();
    GatewayHeaders.apply(restTestClient.get(), userA, UUID.randomUUID(), "USER")
        .uri("/api/shopping-lists/" + listId)
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  @Test
  void apiWithoutGatewayHeadersIs401() {
    restTestClient.get().uri("/api/shopping-lists/x").exchange().expectStatus().isUnauthorized();
  }

  private UUID seedItem(UUID listId, String name) {
    UUID itemId = UUID.randomUUID();
    jdbc.update(
        "insert into list_items (id, list_id, name, quantity, source, checked_off) values (?, ?, ?,"
            + " 1, 'MANUAL', false)",
        itemId,
        listId,
        name);
    return itemId;
  }
}
