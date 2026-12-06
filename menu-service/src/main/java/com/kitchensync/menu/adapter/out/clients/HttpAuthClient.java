package com.kitchensync.menu.adapter.out.clients;

import com.kitchensync.menu.application.AuthClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Adapter: {@link AuthClient} via de singleton {@code authWebClient} (WebClient-singleton-patroon,
 * AGENTS §8.47). Interne route (spec §4.7, V16): {@code GET
 * /internal/households/{id}/diet-profiles} met X-Internal-Secret per-request.
 */
@Component
@ConditionalOnProperty(
    name = "menu.clients.auth.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HttpAuthClient implements AuthClient {

  private final WebClient authWebClient;
  private final String internalSecret;

  public HttpAuthClient(
      WebClient authWebClient,
      @Value("${menu.clients.auth.internal-secret:}") String internalSecret) {
    this.authWebClient = authWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  @SuppressWarnings("unchecked")
  public List<DietProfile> dietProfiles(UUID householdId) {
    List<java.util.Map<String, Object>> result =
        authWebClient
            .get()
            .uri("/internal/households/{id}/diet-profiles", householdId)
            .header("X-Internal-Secret", internalSecret)
            .retrieve()
            .bodyToFlux(new ParameterizedTypeReference<java.util.Map<String, Object>>() {})
            .collectList()
            .block(Duration.ofSeconds(10));
    if (result == null) {
      return List.of();
    }
    return result.stream()
        .map(
            entry ->
                new DietProfile(
                    String.valueOf(entry.get("kind")),
                    UUID.fromString(String.valueOf(entry.get("id"))),
                    String.valueOf(entry.get("displayName")),
                    stringList(entry.get("allergens")),
                    stringList(entry.get("preferences")),
                    stringList(entry.get("dislikes"))))
        .toList();
  }

  private static List<String> stringList(Object value) {
    if (value instanceof List<?> list) {
      return list.stream().map(String::valueOf).toList();
    }
    return List.of();
  }
}
