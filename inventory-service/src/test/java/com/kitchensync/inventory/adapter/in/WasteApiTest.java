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
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): authenticatie via gateway-headers. Tenant-isolatie zit NU
 * in de repository-laag (householdId-scope per query, ArchUnit-gedwongen) — de service zelf "kent"
 * geen tokens meer en kan dus ook niet meer slepen tussen huishoudens; de oude
 * header↔hh-claim-mismatch-test (3c) is daarmee verouderd en is vervangen door een
 * repository-scope-assertie met dezelfde intentie.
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

  @Test
  void summaryCountsTotalPerMonthAndPerCategory() {
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    String vleesId = createProduct("Kipfilet", "5411188117297", "Vlees");

    // Twee weggooi-acties: melk (Vlees-categorie? nee: Zuivel) + handmatig item (Overig).
    String melkItemId = createAndDiscard(zuivelId, "EXPIRED");
    discard(createItem(vleesId, "FRIDGE"), "SPOILED");
    discardManual("Wrakjes brood", "OTHER");

    String summary =
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/waste/summary")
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
  void summaryIsScopedToTheRequestingHousehold() {
    // Data van huishouden A zetten; huishouden B vraagt op → B ziet GEEN records van A. De
    // isolatie zit in de repository-laag (householdId-scope), niet meer in een header-mismatch-
    // filter (JWT-trust-retrofit: de gateway heeft de household-context al gevalideerd).
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    discard(createItem(zuivelId, "FRIDGE"), "EXPIRED");

    UUID householdB = UUID.randomUUID();
    String body =
        GatewayHeaders.apply(restTestClient.get(), UUID.randomUUID(), householdB, "USER")
            .uri("/api/waste/summary")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("\"totalCount\":0");
  }

  @Test
  void listReturnsRecordsWithReasonAndTimestamp() {
    String zuivelId = createProduct("Volle melk", "8712345678906", "Zuivel");
    createAndDiscard(zuivelId, "EXPIRED");

    String list =
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/waste")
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
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/waste?from={from}", futureFrom)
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
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products")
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
    return GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/items")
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
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/items/{id}/discard", itemId)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"reason\":\"" + reason + "\"}")
        .exchange()
        .expectStatus()
        .isOk();
  }

  private void discardManual(String name, String reason) {
    String itemId =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/items")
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
