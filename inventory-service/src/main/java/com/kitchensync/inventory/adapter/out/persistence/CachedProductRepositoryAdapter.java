package com.kitchensync.inventory.adapter.out.persistence;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.Scope;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Catalogus-cache (spec §5.4 laag 2): Caffeine in-process, TTL configureerbaar via {@code
 * inventory.cache.catalog-ttl-seconds} (default 300, env {@code CACHE_TTL_SECONDS}). Decorates de
 * Mongo-implementatie; het domein blijft puur (geen cache-imports). Cache-key =
 * house+filter-combinatie (gebruikersbeslissing slice 3i).
 *
 * <p>Invalidatie (cache-aside, §5.4): elke {@code save} went de hele cache — een mutatie
 * (admin-promotie, fork, productwijziging) is dan direct vers; klant-caches (laag 1/3) laten we via
 * TTL verlopen (bewuste afweging §5.4: geen invalidatie-events over de servicegrens).
 */
@Component
@Primary
public class CachedProductRepositoryAdapter implements ProductRepository {

  private final ProductRepository delegate;
  private final Cache<String, List<Product>> listCache;
  private final Cache<String, Optional<Product>> byIdCache;
  private final Cache<String, Optional<Product>> eanCache;

  public CachedProductRepositoryAdapter(
      @Qualifier("productRepositoryAdapter") ProductRepository delegate,
      @Value("${inventory.cache.catalog-ttl-seconds:300}") long ttlSeconds) {
    this.delegate = delegate;
    Duration ttl = Duration.ofSeconds(Math.max(ttlSeconds, 0));
    this.listCache = Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(5_000).build();
    this.byIdCache = Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(5_000).build();
    this.eanCache = Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(5_000).build();
  }

  // --- Gelezen (cachend) ---

  @Override
  public List<Product> findEffective(
      UUID householdId, String search, String category, Scope scope, int page, int size) {
    String key = listKey(householdId, search, category, scope, page, size);
    return listCache.get(
        key, k -> delegate.findEffective(householdId, search, category, scope, page, size));
  }

  @Override
  public long countEffective(UUID householdId, String search, String category, Scope scope) {
    return delegate.countEffective(householdId, search, category, scope);
  }

  @Override
  public Optional<Product> findById(UUID id) {
    return byIdCache.get(
        id.toString(),
        k ->
            Optional.ofNullable(delegate.findById(id).orElse(null))
                .map(Optional::of)
                .orElse(Optional.empty()));
  }

  @Override
  public Optional<Product> findEffectiveByEan13(String ean13, UUID householdId) {
    String key = ean13 + "|" + householdId;
    return eanCache.get(
        key,
        k ->
            Optional.ofNullable(delegate.findEffectiveByEan13(ean13, householdId).orElse(null))
                .map(Optional::of)
                .orElse(Optional.empty()));
  }

  @Override
  public Optional<Product> findGlobalByEan13(String ean13) {
    return delegate.findGlobalByEan13(ean13);
  }

  @Override
  public List<Product> findPending() {
    return delegate.findPending();
  }

  // --- Geschreven (cache went mee) ---

  @Override
  public Product save(Product product) {
    Product saved = delegate.save(product);
    invalidateAll();
    return saved;
  }

  /** Verwijdert alle entries (na een mutatie: admin-promotie, fork, productwijziging). */
  public void invalidateAll() {
    listCache.invalidateAll();
    byIdCache.invalidateAll();
    eanCache.invalidateAll();
  }

  private static String listKey(
      UUID householdId, String search, String category, Scope scope, int page, int size) {
    return householdId + "|" + search + "|" + category + "|" + scope + "|" + page + "|" + size;
  }
}
