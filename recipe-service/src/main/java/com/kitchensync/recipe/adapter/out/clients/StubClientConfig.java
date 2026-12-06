package com.kitchensync.recipe.adapter.out.clients;

import com.kitchensync.recipe.application.InventoryClient;
import com.kitchensync.recipe.application.LlmClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Stubs voor de app-zonder-LLM (spec §5.1/§5.3 — "nooit faalbaar op AI"). Actief op het {@code
 * stub-clients}-profile: zonder {@code LLM_API_KEY} draait de app altijd rule-based. De stubs zijn
 * bewust dom: {@code complete} gooit {@link LlmClient.LlmUnavailableException} (fallback-pad) en
 * {@code stockedEans}/{@code allergensForEans} leveren lege resultaten.
 *
 * <p>{@code @ConditionalOnMissingBean}: een test die een eigen stub plant (bijv.
 * RecipeAvailabilityApiTest) wint — dan is er maar één InventoryClient/LlmClient in de context
 * (twee beans van hetzelfde type = NoUniqueBeanDefinitionException, gemeten slice 4f).
 *
 * <p>Prod-activering: {@code -Dspring.profiles.active=stub-clients} (compose default). Tests
 * planten een eigen stub in via {@code @TestConfiguration} + {@code @Import}.
 */
@Configuration
@Profile("stub-clients")
public class StubClientConfig {

  @Bean
  @ConditionalOnMissingBean(LlmClient.class)
  public LlmClient stubLlmClient() {
    return new LlmClient() {
      @Override
      public String complete(String systemPrompt, String userPrompt) {
        throw new LlmUnavailableException("Geen LLM geconfigureerd (LLM_API_KEY ontbreekt)", null);
      }
    };
  }

  @Bean
  @ConditionalOnMissingBean(InventoryClient.class)
  public InventoryClient stubInventoryClient() {
    return new InventoryClient() {
      @Override
      public List<String> stockedEans(UUID householdId) {
        return List.of();
      }

      @Override
      public Map<String, List<String>> allergensForEans(List<String> eans, UUID householdId) {
        return Map.of();
      }
    };
  }
}
