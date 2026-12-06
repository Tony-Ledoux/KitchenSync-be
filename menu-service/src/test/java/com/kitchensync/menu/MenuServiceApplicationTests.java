package com.kitchensync.menu;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Smoke test (fase 5): context laadt op Testcontainers-MySQL (schema uit Flyway) en health
 * antwoordt. De API-tests (MenuApiTest) dekken generate/next-week/mutaties.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class MenuServiceApplicationTests {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
  }

  @Autowired private RestTestClient restTestClient;

  @Test
  void contextLoadsAndHealthResponds() {
    String body =
        restTestClient
            .get()
            .uri("/actuator/health")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("UP");
  }
}
