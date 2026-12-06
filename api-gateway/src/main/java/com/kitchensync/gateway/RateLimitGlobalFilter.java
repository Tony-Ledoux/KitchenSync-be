package com.kitchensync.gateway;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Rate limiting (fase 5, default V9 — gebruikersbeslissing dec 2026): in-memory token buckets per
 * client-IP via Caffeine (géén Redis; één gateway-instantie = voldoende voor dev/school). Limieten
 * conform spec §4.7: 100/min {@code /api/**}, 10/min {@code /auth/login}, 30/min {@code /admin/**}.
 *
 * <p>Bucket-per-IP-per-limietgroep: een login-spike blokkeert de rest van het verkeer van dat IP
 * niet. Buckets vervallen na 10min inactiviteit (geheugen begrensd; maximumSize-wacht).
 *
 * <p>429 + {@code Retry-After} ( RFC-6585) + problem+json-body; de client ziet de limiet clearly.
 */
@Component
public class RateLimitGlobalFilter implements GlobalFilter, Ordered {

  /** Limietgroepen: pad-prefix → (requests per minuut). */
  private static final String[][] LIMITS = {
    {"/auth/login", "10"}, {"/admin/", "30"}, {"/api/", "100"}
  };

  private static final Duration BUCKET_TTL = Duration.ofMinutes(10);
  private static final long MAX_BUCKETS = 100_000;

  private final Cache<String, Bucket> buckets =
      Caffeine.newBuilder().expireAfterAccess(BUCKET_TTL).maximumSize(MAX_BUCKETS).build();

  @Override
  public int getOrder() {
    // Vóór de JWT-check: een overspoelde gateway moet goedkoop kunnen weigeren.
    return Ordered.HIGHEST_PRECEDENCE;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    String path = exchange.getRequest().getURI().getPath();
    int limitPerMinute = limitFor(path);
    if (limitPerMinute <= 0) {
      return chain.filter(exchange);
    }
    String ip = clientIp(exchange);
    Bucket bucket = buckets.get(ip + "|" + limitPerMinute, key -> new Bucket(limitPerMinute));
    if (bucket.tryConsume()) {
      return chain.filter(exchange);
    }
    return tooManyRequests(exchange);
  }

  /** Eerste matchende limietgroep (spec §4.7); 0 = niet gelimiteerd. */
  static int limitFor(String path) {
    for (String[] entry : LIMITS) {
      if (path.startsWith(entry[0])) {
        return Integer.parseInt(entry[1]);
      }
    }
    return 0;
  }

  /** Client-IP: X-Forwarded-For (eerste entry) anders de remote address. */
  static String clientIp(ServerWebExchange exchange) {
    String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      return forwarded.split(",")[0].trim();
    }
    var remote = exchange.getRequest().getRemoteAddress();
    return remote == null || remote.getAddress() == null
        ? "unknown"
        : remote.getAddress().getHostAddress();
  }

  private Mono<Void> tooManyRequests(ServerWebExchange exchange) {
    ServerHttpResponse response = exchange.getResponse();
    response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
    response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
    response.getHeaders().set("Retry-After", "60");
    String body =
        """
{"type":"about:blank","title":"Too Many Requests","status":429,"code":"rate-limited","detail":"limiet overschreden — probeer het over een minuut opnieuw"}"""
            .formatted();
    DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
    return response.writeWith(Mono.just(buffer));
  }

  /** Token bucket: capiteit = limiet/minuut, continue refill (1 token per 60s/limiet). */
  static final class Bucket {
    private final double capacity;
    private final double refillPerNano;
    private double tokens;
    private Instant lastRefill = Instant.now();

    Bucket(int limitPerMinute) {
      this.capacity = limitPerMinute;
      this.tokens = limitPerMinute;
      this.refillPerNano = limitPerMinute / (60.0 * 1_000_000_000.0);
    }

    synchronized boolean tryConsume() {
      refill();
      if (tokens >= 1.0) {
        tokens -= 1.0;
        return true;
      }
      return false;
    }

    private void refill() {
      Instant now = Instant.now();
      double elapsedNano = java.time.Duration.between(lastRefill, now).toNanos();
      if (elapsedNano > 0) {
        tokens = Math.min(capacity, tokens + elapsedNano * refillPerNano);
        lastRefill = now;
      }
    }
  }
}
