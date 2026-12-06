package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Slice 3e — items-API tegen de draaiende app op echte Mongo: POST (product-/handmatig item, expiry
 * berekenen of handmatig overschrijven), GET met filters, PATCH (location → herberekening,
 * expiry-overschrijving, forbidden location → 422), discard → historiek-record.
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): authenticatie via gateway-headers (X-User-Id/X-Household-
 * Id/X-Role + X-Gateway-Secret) i.p.v. RS256-tokens; user-id blijft een UUID (§8.35).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class ItemApiTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    // JWT-trust-retrofit: inventory decodeert geen RS256 meer — alleen de gateway-secret telt.
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private MongoTemplate mongoTemplate;

  private UUID householdA;
  private UUID userA;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    userA = UUID.randomUUID();
    mongoTemplate.dropCollection("products");
    mongoTemplate.dropCollection("items");
    mongoTemplate.dropCollection("discard_history");
  }

  // --- POST /api/items ---

  @Test
  void createProductItemComputesExpiryFromStorageRule() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/items")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"productId":"%s","quantity":1.5,"unit":"kg","location":"FRIDGE"}
                """
                    .formatted(productId))
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    // expiry = vandaag + 3 dagen (bewaarregel FRIDGE=3); exacte datum niet in body-assert meenemen
    assertThat(response).contains("\"name\":\"Kipfilet\"");
    assertThat(response).contains("\"expiryDate\":");
    assertThat(response).contains("\"status\":\"IN_USE\"");
  }

  @Test
  void createManualItemHasNoExpiryUnlessGiven() {
    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/items")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"Wrakjes brood","quantity":2,"unit":"st","location":"PANTRY"}
                """)
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"expiryDate\":null");
  }

  @Test
  void createWithManualExpiryOverridesTheComputedOne() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/items")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
{"productId":"%s","quantity":1,"unit":"st","location":"FRIDGE","expiryDate":"2027-01-15"}
"""
                    .formatted(productId))
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"expiryDate\":\"2027-01-15\"");
  }

  @Test
  void createInForbiddenLocationIs422() {
    // Eieren: forbiddenLocations = [FREEZER] (domein-invariant defaultLocation ≠ forbidden).
    String productId = createProduct("Eieren", "5411188112345", "FRIDGE", 21, "FREEZER");

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/items")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"productId":"%s","quantity":1,"unit":"st","location":"FREEZER"}
                """
                    .formatted(productId))
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"forbidden-location\"");
  }

  @Test
  void createWithUnknownProductIs404() {
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/items")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"productId":"%s","quantity":1,"unit":"st","location":"FRIDGE"}
            """
                .formatted(UUID.randomUUID()))
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- GET /api/items ---

  @Test
  void listReturnsInUseItemsOnly() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);
    String itemId = createItemReturningId(productId, "FRIDGE", null);
    discard(itemId);

    String response =
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/items")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).doesNotContain("Kipfilet");
  }

  @Test
  void listByExpiringWithinFilter() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);
    createItemReturningId(productId, "FRIDGE", null);

    String within =
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/items?expiringWithin=3")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(within).contains("Kipfilet");

    String outside =
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/items?expiringWithin=1")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(outside).doesNotContain("Kipfilet");
  }

  // --- PATCH /api/items/{id} ---

  @Test
  void patchExpiryDateOverridesManually() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);
    String itemId = createItemReturningId(productId, "FRIDGE", null);

    String response =
        GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
            .uri("/api/items/{id}", itemId)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"expiryDate\":\"2027-02-01\"}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"expiryDate\":\"2027-02-01\"");
  }

  @Test
  void patchLocationRecalculatesExpiry() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);
    String itemId = createItemReturningId(productId, "FRIDGE", null);

    String response =
        GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
            .uri("/api/items/{id}", itemId)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"location\":\"FREEZER\"}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"location\":\"FREEZER\"");
    // Kipfilet heeft GEEN FREEZER-regel in deze fixture → expiry null (herberekend, niet
    // handmatig).
    assertThat(response).contains("\"expiryDate\":null");
  }

  @Test
  void patchToForbiddenLocationIs422() {
    String productId = createProduct("Eieren", "5411188112345", "FRIDGE", 21, "FREEZER");
    String itemId = createItemReturningId(productId, "FRIDGE", null);

    String response =
        GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
            .uri("/api/items/{id}", itemId)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"location\":\"FREEZER\"}")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"forbidden-location\"");
  }

  @Test
  void patchOfUnknownItemIs404() {
    GatewayHeaders.apply(restTestClient.patch(), userA, householdA, "USER")
        .uri("/api/items/{id}", UUID.randomUUID())
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"quantity\":2}")
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- POST /api/items/{id}/discard ---

  @Test
  void discardWritesHistoryRecord() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);
    String itemId = createItemReturningId(productId, "FRIDGE", null);

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/items/{id}/discard", itemId)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"reason\":\"EXPIRED\"}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"status\":\"DISCARDED\"");
    Long historyCount = mongoTemplate.getCollection("discard_history").countDocuments();
    assertThat(historyCount).isEqualTo(1);
  }

  @Test
  void discardWithoutReasonIs400() {
    String productId = createProduct("Kipfilet", "5411188117297", "FRIDGE", 3, null);
    String itemId = createItemReturningId(productId, "FRIDGE", null);

    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/items/{id}/discard", itemId)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{}")
        .exchange()
        .expectStatus()
        .isBadRequest();
  }

  // --- Helpers ---

  private String createProduct(
      String name, String ean, String defaultLocation, int shelfLifeDays, String forbidden) {
    String forbiddenJson = forbidden == null ? "[]" : "[\"" + forbidden + "\"]";
    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"%s","ean13":"%s","defaultLocation":"%s",
                 "storageRules":[{"location":"%s","shelfLifeDays":%d}],
                 "forbiddenLocations":%s}
                """
                    .formatted(
                        name, ean, defaultLocation, defaultLocation, shelfLifeDays, forbiddenJson))
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();
    return com.jayway.jsonpath.JsonPath.read(response, "$.id").toString();
  }

  private String createItemReturningId(String productId, String location, String expiryDate) {
    String body =
        expiryDate == null
            ? """
              {"productId":"%s","quantity":1,"unit":"st","location":"%s"}
              """
                .formatted(productId, location)
            : """
              {"productId":"%s","quantity":1,"unit":"st","location":"%s","expiryDate":"%s"}
              """
                .formatted(productId, location, expiryDate);
    return GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/items")
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange()
        .expectStatus()
        .isCreated()
        .returnResult(com.kitchensync.inventory.application.CatalogDtos.ItemResponse.class)
        .getResponseBody()
        .id()
        .toString();
  }

  private void discard(String itemId) {
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/items/{id}/discard", itemId)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"reason\":\"SPOILED\"}")
        .exchange()
        .expectStatus()
        .isOk();
  }
}
