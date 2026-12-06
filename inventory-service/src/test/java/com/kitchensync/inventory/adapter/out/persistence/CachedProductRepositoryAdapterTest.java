package com.kitchensync.inventory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Slice 3i — cache-bewaking (§5.5 spy-tests): een tweede GET met dezelfde house+filter-key doet
 * GEEN repository-call; een mutatie (save) went de cache, zodat de volgende GET weer doorbeld. Pure
 * Mockito, geen Spring/Mongo — de cache is een decorator om het port.
 */
class CachedProductRepositoryAdapterTest {

  private ProductRepository delegate;
  private CachedProductRepositoryAdapter repository;

  private final UUID household = UUID.randomUUID();

  @BeforeEach
  void setup() {
    delegate = mock(ProductRepository.class);
    repository = new CachedProductRepositoryAdapter(delegate, 300);
    when(delegate.findEffective(eq(household), any(), any(), any(), anyInt(), anyInt()))
        .thenReturn(List.of(product("Kipfilet")));
    when(delegate.findById(any())).thenReturn(Optional.of(product("Kipfilet")));
    when(delegate.findEffectiveByEan13(any(), any())).thenReturn(Optional.of(product("Kipfilet")));
  }

  @Test
  void secondListCallWithSameKeyDoesNotHitDelegate() {
    repository.findEffective(household, null, null, null, 0, 20);
    repository.findEffective(household, null, null, null, 0, 20);

    verify(delegate, times(1))
        .findEffective(eq(household), any(), any(), any(), anyInt(), anyInt());
  }

  @Test
  void differentFilterIsADifferentKey() {
    repository.findEffective(household, "melk", null, null, 0, 20);
    repository.findEffective(household, "kip", null, null, 0, 20);

    verify(delegate, times(2))
        .findEffective(eq(household), any(), any(), any(), anyInt(), anyInt());
  }

  @Test
  void saveInvalidatesTheCacheSoNextListGoesThrough() {
    repository.findEffective(household, null, null, null, 0, 20);
    repository.save(product("Nieuw product"));
    repository.findEffective(household, null, null, null, 0, 20);

    // Eén list-call vóór de save (cache-hit) + één erna (cache gereset) = 2 delegate-calls.
    verify(delegate, times(2))
        .findEffective(eq(household), any(), any(), any(), anyInt(), anyInt());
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
  void secondEanLookupDoesNotHitDelegate() {
    repository.findEffectiveByEan13("5411188117297", household);
    repository.findEffectiveByEan13("5411188117297", household);

    verify(delegate, times(1)).findEffectiveByEan13("5411188117297", household);
  }

  @Test
  void eanLookupIsScopedPerHousehold() {
    repository.findEffectiveByEan13("5411188117297", household);
    repository.findEffectiveByEan13("5411188117297", UUID.randomUUID());

    verify(delegate, times(2)).findEffectiveByEan13(any(), any());
  }

  @Test
  void missIsAlsoCached() {
    when(delegate.findById(any())).thenReturn(Optional.empty());
    UUID id = UUID.randomUUID();

    repository.findById(id);
    repository.findById(id);

    verify(delegate, times(1)).findById(id);
    assertThat(repository.findById(id)).isEmpty();
  }

  private static Product product(String name) {
    return Product.createHousehold(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "5411188117297",
        name,
        "Vlees",
        null,
        List.of(new StorageRule(StorageLocation.FRIDGE, 3)),
        java.util.Set.of(),
        StorageLocation.FRIDGE);
  }
}
