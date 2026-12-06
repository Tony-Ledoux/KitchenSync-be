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
 * submit-for-review (HOUSEHOLD → PENDING) en fork (ZONDER EAN, 409 already-forked). Tokens via
 * {@link TestTokens}; X-Household-Id hoort bij hh-claim.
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
    registry.add("inventory.jwt.public-key-pem", TestTokens::base64DerPublicKey);
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private MongoTemplate mongoTemplate;

  private UUID householdA;
  private UUID householdB;
  private String tokenA;
  private String tokenB;

  @BeforeEach
  void setup() {
    // Valkuil: token-subs moeten UUID's zijn (auth-service issued UUID-subs) — de
    // controller mapt sub → UUID; "u-a" zou een 400 bad-request geven.
    householdA = UUID.randomUUID();
    householdB = UUID.randomUUID();
    tokenA =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdA, TestTokens.expiresIn()));
    tokenB =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdB, TestTokens.expiresIn()));
    mongoTemplate.dropCollection("products");
  }

  private static String bearer(String token) {
    // Valkuil §8.15: zelf "Bearer " + token — een kaal token geeft een stille 401.
    return "Bearer " + token;
  }

  // --- POST /api/catalog/products (minimale DTO + duplicate-ean 409) ---

  @Test
  void createHouseholdProductWithMinimalDto() {
    String body =
        """
        {"name":"Kipfilet","defaultLocation":"FRIDGE"}
        """;

    String response =
        restTestClient
            .post()
            .uri("/api/catalog/products")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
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
        restTestClient
            .post()
            .uri("/api/catalog/products")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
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

    restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", tokenB)
        .header("X-Household-Id", householdB.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            "{\"name\":\"Volle melk\",\"ean13\":\"8712345678906\",\"defaultLocation\":\"FRIDGE\"}")
        .exchange()
        .expectStatus()
        .isCreated();
  }

  @Test
  void missingNameIs400() {
    restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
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
    createAs(tokenB, householdB, "5411188112345", "Eieren");

    String response =
        restTestClient
            .get()
            .uri("/api/catalog/products")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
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
        restTestClient
            .get()
            .uri("/api/catalog/products/5411188117297")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Kipfilet\"");
  }

  @Test
  void listByUnknownEan13Is404() {
    restTestClient
        .get()
        .uri("/api/catalog/products/0000000000000")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- submit-for-review ---

  @Test
  void submitForReviewMovesHouseholdToPending() {
    String id = createReturningId("5411188117297", "Kipfilet");

    String response =
        restTestClient
            .post()
            .uri("/api/catalog/products/{id}/submit-for-review", id)
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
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
    String id = createAsReturningId(tokenB, householdB, "5411188112345", "Eieren");

    restTestClient
        .post()
        .uri("/api/catalog/products/{id}/submit-for-review", id)
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  // --- fork (zonder EAN + already-forked 409) ---

  @Test
  void forkCreatesHouseholdCopyWithoutEan() {
    String globalId = createGlobal("8712345678906", "Volle melk");

    String response =
        restTestClient
            .post()
            .uri("/api/catalog/products/{id}/fork", globalId)
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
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
        restTestClient
            .post()
            .uri("/api/catalog/products/{id}/fork", globalId)
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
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
    restTestClient
        .post()
        .uri("/api/catalog/products/{id}/fork", householdProductId)
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
  }

  // --- Helpers ---

  private void create(String ean, String name) {
    createAs(tokenA, householdA, ean, name);
  }

  private void createAs(String token, UUID householdId, String ean, String name) {
    restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", token)
        .header("X-Household-Id", householdId.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            "{\"name\":\"%s\",\"ean13\":\"%s\",\"defaultLocation\":\"FRIDGE\"}"
                .formatted(name, ean))
        .exchange()
        .expectStatus()
        .isCreated();
  }

  private String createReturningId(String ean, String name) {
    return createAsReturningId(tokenA, householdA, ean, name);
  }

  private String createAsReturningId(String token, UUID householdId, String ean, String name) {
    return restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", token)
        .header("X-Household-Id", householdId.toString())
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
    restTestClient
        .post()
        .uri("/api/catalog/products/{id}/fork", globalId)
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isCreated();
  }
}
