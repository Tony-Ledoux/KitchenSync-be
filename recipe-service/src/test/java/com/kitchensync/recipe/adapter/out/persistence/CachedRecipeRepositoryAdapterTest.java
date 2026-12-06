package com.kitchensync.recipe.adapter.out.persistence;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Slice 4i — cache-bewaking (§5.5 spy-tests, patroon inventory 3i): een tweede GET met dezelfde
 * house+filter-key doet GEEN repository-call; een mutatie (save) went de cache, zodat de volgende
 * GET weer doorbeld. Pure Mockito, geen Spring/MySQL — de cache is een decorator om het port.
 */
class CachedRecipeRepositoryAdapterTest {

  private RecipeRepository delegate;
  private CachedRecipeRepositoryAdapter repository;

  private final UUID household = UUID.randomUUID();

  @BeforeEach
  void setup() {
    delegate = mock(RecipeRepository.class);
    repository = new CachedRecipeRepositoryAdapter(delegate, 300);
    when(delegate.findEffective(eq(household), any(), any(), anyInt(), anyInt()))
        .thenReturn(List.of(recipe("Pannenkoeken")));
    when(delegate.findById(any())).thenReturn(Optional.of(recipe("Pannenkoeken")));
  }

  @Test
  void secondListCallWithSameKeyDoesNotHitDelegate() {
    repository.findEffective(household, null, null, 0, 20);
    repository.findEffective(household, null, null, 0, 20);

    verify(delegate, times(1)).findEffective(eq(household), any(), any(), anyInt(), anyInt());
  }

  @Test
  void differentTagIsADifferentKey() {
    repository.findEffective(household, "DESSERT", null, 0, 20);
    repository.findEffective(household, "DINER", null, 0, 20);

    verify(delegate, times(2)).findEffective(eq(household), any(), any(), anyInt(), anyInt());
  }

  @Test
  void saveInvalidatesTheCacheSoNextListGoesThrough() {
    repository.findEffective(household, null, null, 0, 20);
    repository.save(recipe("Nieuw recept"));
    repository.findEffective(household, null, null, 0, 20);

    // Eén list-call vóór de save (cache-hit) + één erna (cache gereset) = 2 delegate-calls.
    verify(delegate, times(2)).findEffective(eq(household), any(), any(), anyInt(), anyInt());
    verify(delegate, times(1)).save(any());
  }

  @Test
  void secondFindByIdDoesNotHitDelegate() {
    UUID id = UUID.randomUUID();
    repository.findById(id);
    repository.findById(id);

    verify(delegate, times(1)).findById(id);
  }

  @Test
  void missIsAlsoCached() {
    when(delegate.findById(any())).thenReturn(Optional.empty());
    UUID id = UUID.randomUUID();

    repository.findById(id);
    repository.findById(id);

    verify(delegate, times(1)).findById(id);
    org.assertj.core.api.Assertions.assertThat(repository.findById(id)).isEmpty();
  }

  private static Recipe recipe(String name) {
    return Recipe.createHousehold(
        UUID.randomUUID(),
        UUID.randomUUID(),
        name,
        null,
        2,
        List.of(
            new com.kitchensync.recipe.domain.RecipeIngredient(
                "8712345678906", BigDecimal.ONE, "stuks")),
        java.util.Set.of());
  }
}
