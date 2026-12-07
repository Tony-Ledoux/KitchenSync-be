package com.kitchensync.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Snapshot-test (fase 6): haalt /v3/api-docs op uit de draaiende app en vergelijkt met de
 * gecommitte snapshot docs/api/inventory-service.yaml (genormaliseerd: servers/info genegeerd).
 * Afwijking = rode test met regenerate-hint. Zie docs/api/README.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class OpenApiSnapshotTest {

  private static final Path SNAPSHOT = Path.of("..", "docs", "api", "inventory-service.yaml");

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void mongoProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
  }

  @LocalServerPort private int port;

  @Autowired private RestTestClient restTestClient;

  @Autowired private ObjectMapper objectMapper;

  @Test
  void generatedDocsMatchCommittedSnapshot() throws Exception {
    String json =
        restTestClient
            .get()
            .uri("http://localhost:" + port + "/v3/api-docs")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(json).isNotBlank();

    // Regenerate-modus (mvn -Popenapi test): schrijf de snapshot opnieuw i.p.v. te
    // vergelijken. De property komt uit de openapi-profile in inventory-service/pom.xml.
    if (Boolean.getBoolean("openapi.generate")) {
      Files.createDirectories(SNAPSHOT.getParent());
      Files.writeString(
          SNAPSHOT,
          new tools.jackson.dataformat.yaml.YAMLMapper()
              .writeValueAsString(normalize(objectMapper.readTree(json))));
      return;
    }

    assertThat(Files.exists(SNAPSHOT))
        .as("Snapshot %s bestaat niet — genereer via mvn -Popenapi of handmatig", SNAPSHOT)
        .isTrue();

    JsonNode generated = normalize(objectMapper.readTree(json));
    // Snapshot is YAML; JSON-ObjectMapper kan dat niet — YAMLMapper (Jackson 3) wel.
    JsonNode committed =
        normalize(
            new tools.jackson.dataformat.yaml.YAMLMapper().readTree(Files.readString(SNAPSHOT)));

    assertThat(generated)
        .as("Gegenereerde OpenAPI-docs wijken af van %s — snapshot verversen", SNAPSHOT)
        .isEqualTo(committed);
  }

  /** Verwijdert niet-deterministische velden (servers, info) zodat de vergelijking stabiel is. */
  private JsonNode normalize(JsonNode node) {
    JsonNode copy = node.deepCopy();
    ((tools.jackson.databind.node.ObjectNode) copy).remove("servers");
    ((tools.jackson.databind.node.ObjectNode) copy).remove("info");
    return copy;
  }
}
