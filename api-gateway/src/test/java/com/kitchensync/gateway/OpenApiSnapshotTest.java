package com.kitchensync.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.reactive.server.WebTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Snapshot-test (fase 6): haalt /v3/api-docs op uit de draaiende app en vergelijkt met de
 * gecommitte snapshot docs/api/api-gateway.yaml (genormaliseerd: servers/info genegeerd). Afwijking
 * = rode test met regenerate-hint. Zie docs/api/README.md.
 *
 * <p>De gateway is WebFlux: RestTestClient (servlet) kan hier niet — WebTestClient wordt expliciet
 * gebouwd tegen de poort van de draaiende server (Boot 4 autowiret geen WebTestClient meer; zelfde
 * patroon als ApiGatewayApplicationTests).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiSnapshotTest {

  private static final Path SNAPSHOT = Path.of("..", "docs", "api", "api-gateway.yaml");

  @LocalServerPort private int port;

  @Autowired private ObjectMapper objectMapper;

  @Test
  void generatedDocsMatchCommittedSnapshot() throws Exception {
    String json =
        WebTestClient.bindToServer()
            .baseUrl("http://localhost:" + port)
            .build()
            .get()
            .uri("/v3/api-docs")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody()
            .blockFirst();

    assertThat(json).isNotBlank();

    // Regenerate-modus (mvn -Popenapi test): schrijf de snapshot opnieuw i.p.v. te
    // vergelijken. De property komt uit de openapi-profile in api-gateway/pom.xml.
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
