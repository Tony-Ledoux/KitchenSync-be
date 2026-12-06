package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Slice 3f — afvalhistoriek + summary: GET /api/waste (lijst + venster-filter) en GET
 * /api/waste/summary (totaal, per maand YYYY-MM, per productcategorie; handmatige items → "Overig";
 * gebruikersbeslissing slice 3f).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class WasteApiTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    registry.add("inventory.jwt.public-key-pem", TestTokens::base64DerPublicKey);
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private MongoTemplate mongoTemplate;

  private UUID householdA;
  private String tokenA;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    tokenA =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdA, TestTokens.expiresIn());
    mongoTemplate.dropCollection("products");
    mongoTemplate.dropCollection("items");
    mongoTemplate.dropCollection("discard_history");
  }

  @Test
  void summaryCountsTotalPerMonthAndPerCategory() {
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    String vleesId = createProduct("Kipfilet", "5411188117297", "Vlees");

    // Twee weggooi-acties: melk (Vlees-categorie? nee: Zuivel) + handmatig item (Overig).
    String melkItemId = createAndDiscard(zuivelId, "EXPIRED");
    discard(createItem(vleesId, "FRIDGE"), "SPOILED");
    discardManual("Wrakjes brood", "OTHER");

    String summary =
        restTestClient
            .get()
            .uri("/api/waste/summary")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(summary).contains("\"totalCount\":3");
    // Per maand: alles vandaag → één YYYY-MM-sleutel.
    String currentMonth =
        java.time.YearMonth.now(java.time.ZoneOffset.UTC)
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM"));
    assertThat(summary).contains("\"" + currentMonth + "\":3");
    // Per productcategorie: Zuivel 1, Vlees 1, Overig 1 (handmatig).
    assertThat(summary).contains("\"Zuivel\":1").contains("\"Vlees\":1").contains("\"Overig\":1");
    assertThat(melkItemId).isNotNull();
  }

  @Test
  void summaryIsTenantScoped() {
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    discard(createItem(zuivelId, "FRIDGE"), "EXPIRED");

    // Ander huishouden: hh-claim ≠ header → HouseholdContextFilter 403.
    String otherToken =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", UUID.randomUUID(), TestTokens.expiresIn());

    String body =
        restTestClient
            .get()
            .uri("/api/waste/summary")
            .header("Authorization", otherToken)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isForbidden()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("household-context-mismatch");
  }

  @Test
  void listReturnsRecordsWithReasonAndTimestamp() {
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    createAndDiscard(zuivelId, "EXPIRED");

    String list =
        restTestClient
            .get()
            .uri("/api/waste")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(list).contains("\"name\":\"Volle melk\"");
    assertThat(list).contains("\"reason\":\"EXPIRED\"");
    assertThat(list).contains("\"discardedAt\":");
  }

  @Test
  void listWithWindowFiltersOlderRecords() {
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    createAndDiscard(zuivelId, "EXPIRED");

    // Venster dat alles uitsluit (toekomst) → lege lijst.
    String futureFrom = Instant.now().plus(1, ChronoUnit.DAYS).toString();
    String list =
        restTestClient
            .get()
            .uri("/api/waste?from={from}", futureFrom)
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(list).isEqualTo("[]");
  }

  // --- Helpers ---

  private String createProduct(String name, String ean, String category) {
    String response =
        restTestClient
            .post()
            .uri("/api/catalog/products")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"%s","ean13":"%s","category":"%s","defaultLocation":"FRIDGE",
                 "storageRules":[{"location":"FRIDGE","shelfLifeDays":5}]}
                """
                    .formatted(name, ean, category))
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();
    return com.jayway.jsonpath.JsonPath.read(response, "$.id").toString();
  }

  private String createItem(String productId, String location) {
    return restTestClient
        .post()
        .uri("/api/items")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"productId":"%s","quantity":1,"unit":"st","location":"%s"}
            """
                .formatted(productId, location))
        .exchange()
        .expectStatus()
        .isCreated()
        .returnResult(com.kitchensync.inventory.application.CatalogDtos.ItemResponse.class)
        .getResponseBody()
        .id()
        .toString();
  }

  private String createAndDiscard(String productId, String reason) {
    String itemId = createItem(productId, "FRIDGE");
    discard(itemId, reason);
    return itemId;
  }

  private void discard(String itemId, String reason) {
    restTestClient
        .post()
        .uri("/api/items/{id}/discard", itemId)
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"reason\":\"" + reason + "\"}")
        .exchange()
        .expectStatus()
        .isOk();
  }

  private void discardManual(String name, String reason) {
    String itemId =
        restTestClient
            .post()
            .uri("/api/items")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"%s","quantity":2,"unit":"st","location":"PANTRY"}
                """
                    .formatted(name))
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(com.kitchensync.inventory.application.CatalogDtos.ItemResponse.class)
            .getResponseBody()
            .id()
            .toString();
    discard(itemId, reason);
  }
}
