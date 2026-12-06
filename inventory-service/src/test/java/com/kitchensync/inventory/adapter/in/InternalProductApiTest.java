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
 * V2 (docs/open-questions-fase4-5.md) — interne allergeen-lookup (spec §4.4 allergeen-filter):
 * {@code GET /internal/products/allergens?eans=…&householdId=…} met X-Internal-Secret-guard. De
 * lookup filtert op de effectieve catalogus van het opgegeven huishouden (tenant-isolatie).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class InternalProductApiTest {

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
  void internalAllergensWithoutSecretIs404() {
    String body =
        restTestClient
            .get()
            .uri("/internal/products/allergens?eans=5411188117297&householdId={hh}", householdId)
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"internal-forbidden\"");
  }

  @Test
  void internalAllergensReturnsCatalogAllergens() {
    // PRODUCT met allergeen aanmaken via de publieke API (valid JWT + hh-claim).
    String token =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdId, TestTokens.expiresIn());
    restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", token)
        .header("X-Household-Id", householdId.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"name":"Volle melk","ean13":"8710000000000","defaultLocation":"FRIDGE",
             "allergens":["melk"]}
            """)
        .exchange()
        .expectStatus()
        .isCreated();

    String body =
        restTestClient
            .get()
            .uri("/internal/products/allergens?eans=8710000000000&householdId={hh}", householdId)
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("\"ean13\":\"8710000000000\"");
    assertThat(body).contains("\"allergens\":[\"melk\"]");
  }

  @Test
  void internalAllergensAreScopedToHousehold() {
    // Product van huishouden A: huishouden B ziet het NIET (tenant-isolatie, negative case).
    String token =
        "Bearer "
            + TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdId, TestTokens.expiresIn());
    restTestClient
        .post()
        .uri("/api/catalog/products")
        .header("Authorization", token)
        .header("X-Household-Id", householdId.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"name":"Volle melk","ean13":"8710000000000","defaultLocation":"FRIDGE",
             "allergens":["melk"]}
            """)
        .exchange()
        .expectStatus()
        .isCreated();

    String body =
        restTestClient
            .get()
            .uri(
                "/internal/products/allergens?eans=8710000000000&householdId={hh}",
                UUID.randomUUID())
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).isEqualTo("[]");
  }
}
