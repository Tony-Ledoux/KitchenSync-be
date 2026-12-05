package com.kitchensync.auth;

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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Snapshot-test: haalt /v3/api-docs op uit de draaiende app en vergelijkt met de gecommitte
 * snapshot docs/openapi/auth-service.yaml (genormaliseerd: servers/info genegeerd). Afwijking =
 * rode test met regenerate-hint. Zie docs/openapi/README.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class OpenApiSnapshotTest {

  private static final Path SNAPSHOT = Path.of("..", "docs", "openapi", "auth-service.yaml");

  @SuppressWarnings("resource")
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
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
    // vergelijken. De property komt uit de openapi-profile in auth-service/pom.xml.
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
