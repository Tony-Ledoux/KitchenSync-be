package com.kitchensync.inventory.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Slice 3j — seed-runner: laadt 90 GLOBAL producten uit seed/global-products.json, is idempotent
 * (tweede run = geen duplicates) en elke seed-EAN is in de DB terug te vinden via
 * findGlobalByEan13. Seeding staat default UIT (inventory.seed.enabled=false) — deze test zette hem
 * aan via @DynamicPropertySource.
 */
@SpringBootTest
@Testcontainers
class SeedProductRunnerTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    registry.add("inventory.seed.enabled", () -> "true");
  }

  @Autowired SeedProductRunner runner;
  @Autowired MongoTemplate mongoTemplate;
  @Autowired com.kitchensync.inventory.domain.ProductRepository products;

  @Test
  void seedsLoadAndSecondRunDoesNotDuplicate() throws Exception {
    // De runner draaide al bij context-start (ApplicationRunner).
    long afterFirst = mongoTemplate.getCollection("products").countDocuments();
    assertThat(afterFirst).isEqualTo(90);

    runner.run(null);
    assertThat(mongoTemplate.getCollection("products").countDocuments()).isEqualTo(90);
  }

  @Test
  void everySeedEanIsFindableAsGlobal() throws Exception {
    try (InputStream in =
        getClass().getClassLoader().getResourceAsStream("seed/global-products.json"); ) {
      String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      JsonNode root = new ObjectMapper().readTree(json);
      int checked = 0;
      for (JsonNode seed : root) {
        String ean = seed.path("ean13").asString();
        assertThat(products.findGlobalByEan13(ean))
            .as("seed-EAN %s moet als GLOBAL terug te vinden zijn", ean)
            .isPresent();
        checked++;
      }
      assertThat(checked).isEqualTo(90);
    }
  }
}
