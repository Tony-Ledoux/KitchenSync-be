package com.kitchensync.menu.adapter.out.clients;

import com.kitchensync.menu.application.AuthClient;
import com.kitchensync.menu.application.InventoryClient;
import com.kitchensync.menu.application.LlmClient;
import com.kitchensync.menu.application.RecipeClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Stubs voor de app-zonder-clients (spec §5.1 — "nooit faalbaar"). Actief op het {@code
 * stub-clients}-profile: zonder downstream-services draait de app met lege resultaten; de LLM-stub
 * gooit {@link LlmClient.LlmUnavailableException} → rules-fallback.
 *
 * <p>{@code @ConditionalOnMissingBean}: een test die een eigen stub plant wint — dan is er maar één
 * bean per type (twee beans van hetzelfde type = NoUniqueBeanDefinitionException, AGENTS §8.49).
 *
 * <p>Prod-activering: {@code -Dspring.profiles.active=stub-clients}. Tests planten een eigen stub
 * in via {@code @TestConfiguration} + {@code @Import} (+ {@code @Primary} indien nodig).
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
  @ConditionalOnMissingBean(AuthClient.class)
  public AuthClient stubAuthClient() {
    return new AuthClient() {
      @Override
      public List<DietProfile> dietProfiles(UUID householdId) {
        return List.of();
      }
    };
  }

  @Bean
  @ConditionalOnMissingBean(RecipeClient.class)
  public RecipeClient stubRecipeClient() {
    return new RecipeClient() {
      @Override
      public List<RecipeSummary> effectiveRecipes(UUID householdId) {
        return List.of();
      }
    };
  }

  @Bean
  @ConditionalOnMissingBean(InventoryClient.class)
  public InventoryClient stubInventoryClient() {
    return new InventoryClient() {
      @Override
      public List<StockItem> stock(UUID householdId) {
        return List.of();
      }

      @Override
      public Map<String, List<String>> allergensForEans(List<String> eans, UUID householdId) {
        return Map.of();
      }
    };
  }
}
