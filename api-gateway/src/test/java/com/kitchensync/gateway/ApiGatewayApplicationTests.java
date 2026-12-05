package com.kitchensync.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Fase 1 smoke test: context laadt, actuator health antwoordt. Bevestigt dat de Cloud 2025.1
 * gateway-starter correct op Boot 4.1 draait (artifact + property-root).
 *
 * <p>De gateway is reactief (WebFlux): RestTestClient (servlet-gebaseerd) kan hier niet. De
 * WebTestClient is expliciet gebouwd i.p.v. ge-injecteerd (Boot 4 autowiret geen WebTestClient
 * meer; we bouwen hem tegen de poort van de draaiende server).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiGatewayApplicationTests {

  @LocalServerPort private int port;

  @Test
  void contextLoadsAndGatewayResponds() {
    WebTestClient.bindToServer()
        .baseUrl("http://localhost:" + port)
        .build()
        .get()
        .uri("/actuator/health")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.status")
        .isEqualTo("UP");
  }
}
