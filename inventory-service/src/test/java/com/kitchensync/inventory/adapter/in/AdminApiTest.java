package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Slice 3g — admin-catalogus (spec §4.2): submit-queue, approve (PENDING → GLOBAL), reject
 * (+reason), directe GLOBAL-aanmaak met EAN-uniciteits-check. ROLE_ADMIN afgedwongen door
 * SecurityConfig (USER → 403).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class AdminApiTest {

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
  private String userToken;
  private String adminToken;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    userToken =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdA, TestTokens.expiresIn());
    adminToken =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "ADMIN", householdA, TestTokens.expiresIn());
    mongoTemplate.dropCollection("products");
  }

  @Test
  void userOnAdminPathIs403() {
    restTestClient
        .get()
        .uri("/admin/submissions")
        .header("Authorization", userToken)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  @Test
  void submissionsListsPendingProducts() {
    String productId = createHouseholdProduct("Kipfilet", "5411188117297");
    submitForReview(productId);
    // Een GLOBAL product hoort niet in de queue.
    createGlobalProduct("Volle melk", "8712345678906");

    String response =
        restTestClient
            .get()
            .uri("/admin/submissions")
            .header("Authorization", adminToken)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("Kipfilet").doesNotContain("Volle melk");
  }

  @Test
  void approveMovesPendingToGlobalAndVisibleEverywhere() {
    String productId = createHouseholdProduct("Kipfilet", "5411188117297");
    submitForReview(productId);

    String response =
        restTestClient
            .post()
            .uri("/admin/submissions/products/{id}/approve", productId)
            .header("Authorization", adminToken)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"scope\":\"GLOBAL\"");
    // Audit blijft bewaard (spec §4.2: submittedBy/submittedAt).
    assertThat(response).contains("\"submittedByUserId\":");

    // Het product is nu effectief voor een ANDER huishouden (hh-claim == header!).
    java.util.UUID otherHousehold = UUID.randomUUID();
    String otherToken =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", otherHousehold, TestTokens.expiresIn());
    String list =
        restTestClient
            .get()
            .uri("/api/catalog/products")
            .header("Authorization", otherToken)
            .header("X-Household-Id", otherHousehold.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(list).contains("Kipfilet");
  }

  @Test
  void rejectMovesPendingBackToHouseholdWithReason() {
    String productId = createHouseholdProduct("Kipfilet", "5411188117297");
    submitForReview(productId);

    String response =
        restTestClient
            .post()
            .uri("/admin/submissions/products/{id}/reject", productId)
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"reason\":\"Dubbele entry van bestaand product\"}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"scope\":\"HOUSEHOLD\"");
    assertThat(response).contains("\"rejectionReason\":\"Dubbele entry van bestaand product\"");
  }

  @Test
  void rejectWithoutReasonIs400() {
    String productId = createHouseholdProduct("Kipfilet", "5411188117297");
    submitForReview(productId);

    restTestClient
        .post()
        .uri("/admin/submissions/products/{id}/reject", productId)
        .header("Authorization", adminToken)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{}")
        .exchange()
        .expectStatus()
        .isBadRequest();
  }

  @Test
  void approveOfNonPendingIs422() {
    String productId = createHouseholdProduct("Kipfilet", "5411188117297");

    String response =
        restTestClient
            .post()
            .uri("/admin/submissions/products/{id}/approve", productId)
            .header("Authorization", adminToken)
            .exchange()
            // Valkuil §8.14: geen isUnprocessableContent() — vergelijk de status.
            .expectStatus()
            .isEqualTo(org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"not-allowed\"");
  }

  @Test
  void createGlobalProductWithDuplicateEanIs409() {
    createGlobalProduct("Volle melk", "8712345678906");

    String response =
        restTestClient
            .post()
            .uri("/admin/products")
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"Andere melk","ean13":"8712345678906","defaultLocation":"FRIDGE"}
                """)
            .exchange()
            // Valkuil §8.14: geen isConflict() — vergelijk de status.
            .expectStatus()
            .isEqualTo(org.springframework.http.HttpStatus.CONFLICT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"duplicate-ean\"");
  }

  @Test
  void createGlobalProductSucceeds() {
    String response =
        restTestClient
            .post()
            .uri("/admin/products")
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"Volle melk","ean13":"8712345678906","category":"Zuivel",
                 "defaultLocation":"FRIDGE",
                 "storageRules":[{"location":"FRIDGE","shelfLifeDays":5}]}
                """)
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"scope\":\"GLOBAL\"");
    assertThat(response).contains("\"ean13\":\"8712345678906\"");
  }

  // --- Helpers ---

  private String createHouseholdProduct(String name, String ean) {
    return restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", userToken)
        .header("X-Household-Id", householdA.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"name":"%s","ean13":"%s","defaultLocation":"FRIDGE",
             "storageRules":[{"location":"FRIDGE","shelfLifeDays":3}]}
            """
                .formatted(name, ean))
        .exchange()
        .expectStatus()
        .isCreated()
        .returnResult(com.kitchensync.inventory.application.CatalogDtos.ProductResponse.class)
        .getResponseBody()
        .id()
        .toString();
  }

  private void submitForReview(String productId) {
    restTestClient
        .post()
        .uri("/api/catalog/products/{id}/submit-for-review", productId)
        .header("Authorization", userToken)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isOk();
  }

  private void createGlobalProduct(String name, String ean) {
    restTestClient
        .post()
        .uri("/admin/products")
        .header("Authorization", adminToken)
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"name":"%s","ean13":"%s","defaultLocation":"FRIDGE"}
            """
                .formatted(name, ean))
        .exchange()
        .expectStatus()
        .isCreated();
  }
}
