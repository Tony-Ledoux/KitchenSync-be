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
 * Slice 3h — interne API (spec §4.7): GET /internal/items?householdId=… met
 * X-Internal-Secret-guard. Zonder/verkeerd secret → 404 internal-forbidden (de gateway routet
 * /internal/** nooit naar buiten); met secret + geldige householdId → de voorraad.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class InternalItemApiTest {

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

  private UUID householdId;

  @BeforeEach
  void setup() {
    householdId = UUID.randomUUID();
    mongoTemplate.dropCollection("products");
    mongoTemplate.dropCollection("items");
    mongoTemplate.dropCollection("discard_history");
  }

  @Test
  void internalItemsWithoutSecretIs404() {
    String body =
        restTestClient
            .get()
            .uri("/internal/items?householdId={hh}", householdId)
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"internal-forbidden\"");
  }

  @Test
  void internalItemsWithWrongSecretIs404() {
    restTestClient
        .get()
        .uri("/internal/items?householdId={hh}", householdId)
        .header("X-Internal-Secret", "fout-secret")
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  @Test
  void internalItemsWithSecretReturnsHouseholdStock() {
    // Eerst een item zetten via de publieke API (valid JWT + hh-claim).
    String token =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdId, TestTokens.expiresIn());
    String productId =
        restTestClient
            .post()
            .uri("/api/catalog/products")
            .header("Authorization", token)
            .header("X-Household-Id", householdId.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"name":"Kipfilet","ean13":"5411188117297","defaultLocation":"FRIDGE",
                 "storageRules":[{"location":"FRIDGE","shelfLifeDays":3}]}
                """)
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(com.kitchensync.inventory.application.CatalogDtos.ProductResponse.class)
            .getResponseBody()
            .id()
            .toString();
    restTestClient
        .post()
        .uri("/api/items")
        .header("Authorization", token)
        .header("X-Household-Id", householdId.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"productId":"%s","quantity":1,"unit":"kg","location":"FRIDGE"}
            """
                .formatted(productId))
        .exchange()
        .expectStatus()
        .isCreated();

    String body =
        restTestClient
            .get()
            .uri("/internal/items?householdId={hh}", householdId)
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Kipfilet");
  }

  @Test
  void internalItemsForUnknownHouseholdIsEmptyList() {
    String body =
        restTestClient
            .get()
            .uri("/internal/items?householdId={hh}", UUID.randomUUID())
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).isEqualTo("[]");
  }
}
