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
 * Slice 3d — catalogus-API tegen de draaiende app op echte Mongo (Testcontainers): GET list/detail
 * (effectieve catalogus + tenant-isolatie), POST HOUSEHOLD (minimale DTO, 409 duplicate-ean),
 * submit-for-review (HOUSEHOLD → PENDING) en fork (ZONDER EAN, 409 already-forked).
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): tests sturen gateway-headers (X-User-Id/X-Household-Id/
 * X-Role + X-Gateway-Secret) i.p.v. RS256-tokens; subs blijven UUID's (§8.35).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class CatalogApiTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    registry.add("inventory.gateway.secret", () -> "test-gateway-secret");
    // JWT-trust-retrofit: inventory decodeert geen RS256 meer — de dev-public-key uit de
    // test-yml is niet meer nodig (alleen inventory.gateway.secret telt).
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private MongoTemplate mongoTemplate;

  private UUID householdA;
  private UUID householdB;
  private UUID userA;
  private UUID userB;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    householdB = UUID.randomUUID();
    userA = UUID.randomUUID();
    userB = UUID.randomUUID();
    mongoTemplate.dropCollection("products");
  }

  /**
   * Gateway-headers-set (JWT-trust): userId + household + role + secret. Overloaden op het concrete
   * type (RequestHeadersUriSpec / RequestBodyUriSpec) — generiek zou de chain-caputure breken
   * (gemeten, compile-fout). De headers worden vóór uri/body gezet; de chain blijft fluent.
   */
  private RestTestClient.RequestHeadersUriSpec<?> gw(
      RestTestClient.RequestHeadersUriSpec<?> spec, UUID userId, UUID householdId, String role) {
    return (RestTestClient.RequestHeadersUriSpec<?>)
        spec.header("X-User-Id", userId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", role)
            .header("X-Gateway-Secret", "test-gateway-secret");
  }

  private RestTestClient.RequestBodyUriSpec gw(
      RestTestClient.RequestBodyUriSpec spec, UUID userId, UUID householdId, String role) {
    return (RestTestClient.RequestBodyUriSpec)
        spec.header("X-User-Id", userId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", role)
            .header("X-Gateway-Secret", "test-gateway-secret");
  }

  // --- POST /api/catalog/products (minimale DTO + duplicate-ean 409) ---

  @Test
  void createHouseholdProductWithMinimalDto() {
    String body =
        """
        {"name":"Kipfilet","defaultLocation":"FRIDGE"}
        """;

    String response =
        gw(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Kipfilet\"");
    assertThat(response).contains("\"scope\":\"HOUSEHOLD\"");
    assertThat(response).contains("\"defaultLocation\":\"FRIDGE\"");
  }

  @Test
  void duplicateEanInSameHouseholdIs409() {
    create("8712345678906", "Volle melk");

    String response =
        gw(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                "{\"name\":\"Andere"
                    + " melk\",\"ean13\":\"8712345678906\",\"defaultLocation\":\"FRIDGE\"}")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.CONFLICT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"duplicate-ean\"");
  }

  @Test
  void sameEanInAnotherHouseholdIsAllowed() {
    create("8712345678906", "Volle melk");

    gw(restTestClient.post(), userB, householdB, "USER")
        .uri("/api/catalog/products")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            "{\"name\":\"Volle melk\",\"ean13\":\"8712345678906\",\"defaultLocation\":\"FRIDGE\"}")
        .exchange()
        .expectStatus()
        .isCreated();
  }

  @Test
  void missingNameIs400() {
    gw(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/catalog/products")
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"defaultLocation\":\"FRIDGE\"}")
        .exchange()
        .expectStatus()
        .isBadRequest();
  }

  // --- GET /api/catalog/products (effectieve catalogus + filters) ---

  @Test
  void listShowsGlobalAndOwnHouseholdOnly() {
    // GLOBAL via repository-path (admin-flow komt slice 3g); hier direct in Mongo zetten.
    mongoTemplate.save(
        com.kitchensync.inventory.adapter.out.persistence.ProductEntityTestAccess.globalEntity(
            "8712345678906", "Volle melk"));
    create("5411188117297", "Kipfilet");
    createAs(userB, householdB, "5411188112345", "Eieren");

    String response =
        gw(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/catalog/products")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("Volle melk").contains("Kipfilet").doesNotContain("Eieren");
    assertThat(response).contains("\"total\":2");
  }

  @Test
  void listByEan13FindsOwnProduct() {
    create("5411188117297", "Kipfilet");

    String response =
        gw(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/catalog/products/5411188117297")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Kipfilet\"");
  }

  @Test
  void listByUnknownEan13Is404() {
    gw(restTestClient.get(), userA, householdA, "USER")
        .uri("/api/catalog/products/0000000000000")
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- submit-for-review ---

  @Test
  void submitForReviewMovesHouseholdToPending() {
    String id = createReturningId("5411188117297", "Kipfilet");

    String response =
        gw(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products/{id}/submit-for-review", id)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"scope\":\"PENDING\"");
    assertThat(response).contains("\"submittedByUserId\":");
  }

  @Test
  void submitOfForeignProductIs403() {
    String id = createAsReturningId(userB, householdB, "5411188112345", "Eieren");

    gw(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/catalog/products/{id}/submit-for-review", id)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  // --- fork (zonder EAN + already-forked 409) ---

  @Test
  void forkCreatesHouseholdCopyWithoutEan() {
    String globalId = createGlobal("8712345678906", "Volle melk");

    String response =
        gw(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products/{id}/fork", globalId)
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"ean13\":null");
    assertThat(response).contains("\"scope\":\"HOUSEHOLD\"");
    assertThat(response).contains("\"forkedFromProductId\":\"" + globalId + "\"");
  }

  @Test
  void secondForkOfSameGlobalIs409() {
    String globalId = createGlobal("8712345678906", "Volle melk");
    fork(globalId);

    String response =
        gw(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/catalog/products/{id}/fork", globalId)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.CONFLICT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"already-forked\"");
  }

  @Test
  void forkOfHouseholdProductIs422() {
    String householdProductId = createReturningId("5411188117297", "Kipfilet");

    // Valkuil §8.14: geen isUnprocessableContent() in RestTestClient — vergelijk de status.
    gw(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/catalog/products/{id}/fork", householdProductId)
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
  }

  // --- Helpers ---

  private void create(String ean, String name) {
    createAs(userA, householdA, ean, name);
  }

  private void createAs(UUID userId, UUID householdId, String ean, String name) {
    gw(restTestClient.post(), userId, householdId, "USER")
        .uri("/api/catalog/products")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            "{\"name\":\"%s\",\"ean13\":\"%s\",\"defaultLocation\":\"FRIDGE\"}"
                .formatted(name, ean))
        .exchange()
        .expectStatus()
        .isCreated();
  }

  private String createReturningId(String ean, String name) {
    return createAsReturningId(userA, householdA, ean, name);
  }

  private String createAsReturningId(UUID userId, UUID householdId, String ean, String name) {
    return gw(restTestClient.post(), userId, householdId, "USER")
        .uri("/api/catalog/products")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            "{\"name\":\"%s\",\"ean13\":\"%s\",\"defaultLocation\":\"FRIDGE\"}"
                .formatted(name, ean))
        .exchange()
        .expectStatus()
        .isCreated()
        .returnResult(com.kitchensync.inventory.application.CatalogDtos.ProductResponse.class)
        .getResponseBody()
        .id()
        .toString();
  }

  private String createGlobal(String ean, String name) {
    return com.kitchensync.inventory.adapter.out.persistence.ProductEntityTestAccess.saveGlobal(
            mongoTemplate, ean, name)
        .toString();
  }

  private void fork(String globalId) {
    gw(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/catalog/products/{id}/fork", globalId)
        .exchange()
        .expectStatus()
        .isCreated();
  }
}
