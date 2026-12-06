package com.kitchensync.menu.adapter.out.clients;

import com.kitchensync.menu.application.LlmClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * OpenAI-compatibele chat-completions-adapter (spec §5.1, V15: port per service). Actief alleen met
 * {@code LLM_BASE_URL} + {@code LLM_API_KEY} (config-driven; zonder sleutel bestaat de bean niet →
 * MenuUseCases valt terug op rules-fallback). Timeout 15s (§5.1); elke fout/timeout wordt gewrapt
 * in {@link LlmClient.LlmUnavailableException} — de aanroeper is nooit faalbaar.
 *
 * <p>De prompt-template zelf（§5.2-context + catalogus）komt in een latere slice; deze adapter levert
 * de ruwe complete()-roep tegen het OpenAI-compatibele endpoint ({@code /chat/completions}).
 */
@Component
@ConditionalOnProperty(name = "menu.clients.llm.base-url")
public class OpenAiLlmClient implements LlmClient {

  private final WebClient webClient;
  private final String model;
  private final Duration timeout;

  public OpenAiLlmClient(
      @Value("${menu.clients.llm.base-url}") String baseUrl,
      @Value("${menu.clients.llm.api-key}") String apiKey,
      @Value("${menu.clients.llm.model:gpt-4o-mini}") String model,
      @Value("${menu.clients.llm.timeout-seconds:15}") long timeoutSeconds) {
    this.model = model;
    this.timeout = Duration.ofSeconds(timeoutSeconds);
    this.webClient =
        WebClient.builder()
            .baseUrl(baseUrl)
            .defaultHeader("Authorization", "Bearer " + apiKey)
            .build();
  }

  @Override
  @SuppressWarnings("unchecked")
  public String complete(String systemPrompt, String userPrompt) {
    try {
      Map<String, Object> response =
          webClient
              .post()
              .uri("/chat/completions")
              .bodyValue(
                  Map.of(
                      "model",
                      model,
                      "messages",
                      java.util.List.of(
                          Map.of("role", "system", "content", systemPrompt),
                          Map.of("role", "user", "content", userPrompt))))
              .retrieve()
              .bodyToMono(Map.class)
              .block(timeout);
      if (response == null) {
        throw new LlmUnavailableException("LLM-antwoord leeg (timeout?)", null);
      }
      return extractContent(response);
    } catch (LlmUnavailableException e) {
      throw e;
    } catch (Exception e) {
      throw new LlmUnavailableException("LLM-aanroep mislukt: " + e.getMessage(), e);
    }
  }

  @SuppressWarnings("unchecked")
  private static String extractContent(Map<String, Object> response) {
    Object choices = response.get("choices");
    if (choices instanceof java.util.List<?> list
        && !list.isEmpty()
        && list.getFirst() instanceof Map<?, ?> choice
        && choice.get("message") instanceof Map<?, ?> message) {
      return String.valueOf(message.get("content"));
    }
    throw new LlmUnavailableException("LLM-antwoord had geen keuzen/message", null);
  }
}
