package com.kitchensync.recipe.adapter.out.persistence;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeRepository;
import com.kitchensync.recipe.domain.Scope;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Catalogus-cache (spec §5.4 laag 2, slice 4i): Caffeine in-process, TTL configureerbaar via {@code
 * recipe.cache.catalog-ttl-seconds} (default 300, env {@code CACHE_TTL_SECONDS}). Decorates de
 * JPA-implementatie; het domein blijft puur (geen cache-imports). Cache-key =
 * house+filter-combinatie (patroon inventory slice 3i).
 *
 * <p>Invalidatie (cache-aside, §5.4): elke {@code save} went de hele cache — een mutatie (submit,
 * fork, admin-promotie, admin-update) is dan direct vers; klant-caches (laag 1/3) laten we via TTL
 * verlopen (bewuste afweging §5.4: geen invalidatie-events over de servicegrens).
 */
@Component
@Primary
public class CachedRecipeRepositoryAdapter implements RecipeRepository {

  private final RecipeRepository delegate;
  private final Cache<String, List<Recipe>> listCache;
  private final Cache<String, Optional<Recipe>> byIdCache;

  public CachedRecipeRepositoryAdapter(
      @Qualifier("jpaRecipeRepositoryAdapter") RecipeRepository delegate,
      @Value("${recipe.cache.catalog-ttl-seconds:300}") long ttlSeconds) {
    this.delegate = delegate;
    Duration ttl = Duration.ofSeconds(Math.max(ttlSeconds, 0));
    this.listCache = Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(5_000).build();
    this.byIdCache = Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(5_000).build();
  }

  // --- Gelezen (cachend) ---

  @Override
  public List<Recipe> findEffective(UUID householdId, String tag, Scope scope, int page, int size) {
    String key = listKey(householdId, tag, scope, page, size);
    return listCache.get(key, k -> delegate.findEffective(householdId, tag, scope, page, size));
  }

  @Override
  public long countEffective(UUID householdId, String tag, Scope scope) {
    return delegate.countEffective(householdId, tag, scope);
  }

  @Override
  public Optional<Recipe> findById(UUID id) {
    return byIdCache.get(
        id.toString(),
        k ->
            Optional.ofNullable(delegate.findById(id).orElse(null))
                .map(Optional::of)
                .orElse(Optional.empty()));
  }

  @Override
  public List<Recipe> findPending() {
    return delegate.findPending();
  }

  @Override
  public List<Recipe> findAll() {
    return delegate.findAll();
  }

  // --- Geschreven (cache went mee) ---

  @Override
  public Recipe save(Recipe recipe) {
    Recipe saved = delegate.save(recipe);
    invalidateAll();
    return saved;
  }

  /** Verwijdert alle entries (na een mutatie: submit, fork, admin-promotie, admin-update). */
  public void invalidateAll() {
    listCache.invalidateAll();
    byIdCache.invalidateAll();
  }

  private static String listKey(UUID householdId, String tag, Scope scope, int page, int size) {
    return householdId + "|" + tag + "|" + scope + "|" + page + "|" + size;
  }
}
