package com.kitchensync.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

/** Rate limiting (default V9): limieten per pad-groep, per-IP buckets, 429 bij overschrijding. */
class RateLimitGlobalFilterTest {

  private final RateLimitGlobalFilter filter = new RateLimitGlobalFilter();

  @Test
  void limitGroupsMatchSpec() {
    assertThat(RateLimitGlobalFilter.limitFor("/api/items")).isEqualTo(100);
    assertThat(RateLimitGlobalFilter.limitFor("/api/recipes/available")).isEqualTo(100);
    assertThat(RateLimitGlobalFilter.limitFor("/auth/login")).isEqualTo(10);
    assertThat(RateLimitGlobalFilter.limitFor("/admin/products")).isEqualTo(30);
    // Niet gelimiteerd: open poorten buiten de(login) en actuator.
    assertThat(RateLimitGlobalFilter.limitFor("/auth/register")).isEqualTo(0);
    assertThat(RateLimitGlobalFilter.limitFor("/actuator/health")).isEqualTo(0);
  }

  @Test
  void clientIpUsesForwardedForFirstEntry() {
    MockServerWebExchange exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/items").header("X-Forwarded-For", "9.9.9.9, 10.0.0.1"));
    assertThat(RateLimitGlobalFilter.clientIp(exchange)).isEqualTo("9.9.9.9");
  }

  @Test
  void clientIpFallsBackToRemoteAddress() {
    MockServerWebExchange exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/items")
                .remoteAddress(new InetSocketAddress("192.168.1.5", 1234)));
    assertThat(RateLimitGlobalFilter.clientIp(exchange)).isEqualTo("192.168.1.5");
  }

  @Test
  void burstWithinLimitPasses() {
    // /api/**: 100/min — 100 opeenvolgende requests moeten slagen (bucket start vol).
    MockServerHttpResponse last = null;
    for (int i = 0; i < 100; i++) {
      MockServerWebExchange exchange = exchangeFor("/api/items", "1.1.1.1");
      last = exchange.getResponse();
      filter.filter(exchange, ex -> Mono.empty()).block();
    }
    assertThat(last.getStatusCode()).isNull(); // geen 429 geschreven
  }

  @Test
  void burstOverLimitIs429() {
    // /auth/login: 10/min — de 11e request within dezelfde seconde moet 429 geven.
    MockServerHttpResponse last = null;
    for (int i = 0; i < 11; i++) {
      MockServerWebExchange exchange = exchangeFor("/auth/login", "2.2.2.2");
      last = exchange.getResponse();
      filter.filter(exchange, ex -> Mono.empty()).block();
    }
    assertThat(last.getStatusCode().value()).isEqualTo(429);
    assertThat(last.getHeaders().getFirst("Retry-After")).isEqualTo("60");
  }

  @Test
  void differentIpsHaveSeparateBuckets() {
    // IP A verbruist zijn login-bucket; IP B moet nog kunnen.
    for (int i = 0; i < 10; i++) {
      filter.filter(exchangeFor("/auth/login", "3.3.3.3"), ex -> Mono.empty()).block();
    }
    MockServerWebExchange exchangeB = exchangeFor("/auth/login", "4.4.4.4");
    filter.filter(exchangeB, ex -> Mono.empty()).block();
    assertThat(exchangeB.getResponse().getStatusCode()).isNull(); // B is niet geblokkeerd door A
  }

  // --- Helper: verse exchange per request (buckets zitten in de filter, per IP) ---

  private MockServerWebExchange exchangeFor(String path, String ip) {
    return MockServerWebExchange.from(
        MockServerHttpRequest.get(path).remoteAddress(new InetSocketAddress(ip, 1234)));
  }
}
