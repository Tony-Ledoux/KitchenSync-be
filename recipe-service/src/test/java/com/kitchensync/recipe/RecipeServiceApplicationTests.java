package com.kitchensync.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Smoke test + Testcontainers MySQL (mysql:8.4, gepind — AGENTS §8.4): context laadt met echte
 * MySQL (Flyway V1 draait) en health-antwoordt. De fase-1-exclusies in de test-yml zijn verwijderd
 * (valkuil §8.8).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class RecipeServiceApplicationTests {

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
  }

  @LocalServerPort private int port;

  @Autowired private RestTestClient restTestClient;

  @Test
  void contextLoadsAndHealthResponds() {
    String body =
        restTestClient
            .get()
            .uri("http://localhost:" + port + "/actuator/health")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("UP");
  }
}
