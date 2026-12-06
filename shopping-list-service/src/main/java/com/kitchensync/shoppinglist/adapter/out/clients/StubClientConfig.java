package com.kitchensync.shoppinglist.adapter.out.clients;

import com.kitchensync.shoppinglist.application.InventoryClient;
import com.kitchensync.shoppinglist.application.MenuClient;
import com.kitchensync.shoppinglist.application.RecipeClient;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Stubs voor de app-zonder-clients. Actief op het {@code stub-clients}-profile: zonder
 * downstream-services draait de app met lege resultaten (generate → 409 geen-menu; stock leeg).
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
  @ConditionalOnMissingBean(MenuClient.class)
  public MenuClient stubMenuClient() {
    return new MenuClient() {
      @Override
      public ActiveMenu activeMenu(UUID householdId, LocalDate weekStart) {
        return null; // geen menu → generate geeft 409 (V13)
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
      public Map<String, String> productNames(List<String> eans, UUID householdId) {
        return Map.of();
      }
    };
  }

  @Bean
  @ConditionalOnMissingBean(RecipeClient.class)
  public RecipeClient stubRecipeClient() {
    return new RecipeClient() {
      @Override
      public List<String> ingredientEans(UUID recipeId, UUID householdId) {
        return List.of();
      }
    };
  }
}
