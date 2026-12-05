package com.kitchensync.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Fase 1 smoke test: context laadt zonder MongoDB en health-antwoordt. Volledige
 * Testcontainers-integratietests komen in fase 3.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class InventoryServiceApplicationTests {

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
