package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.Scope;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Adapter: implementeert {@link ProductRepository} op MongoDB. De effectieve-catalogus-query (spec
 * §3.3) is een {@code $or}: GLOBAL, eigen HOUSEHOLD of eigen PENDING — tenant-isolatie zit in de
 * query zelf (ArchUnit-regel 4).
 */
@Component
class ProductRepositoryAdapter implements ProductRepository {

  private final SpringDataProductRepo repo;
  private final MongoTemplate mongo;

  ProductRepositoryAdapter(SpringDataProductRepo repo, MongoTemplate mongo) {
    this.repo = repo;
    this.mongo = mongo;
  }

  @Override
  public Product save(Product product) {
    return repo.save(ProductEntity.fromDomain(product)).toDomain();
  }

  @Override
  public Optional<Product> findEffectiveByEan13(String ean13, UUID householdId) {
    // Composeer de effectieve-cataloguscriteria + EAN-voorwaarde in ÉÉN andOperator.
    // new Query(fieldless orCriteria) + addCriteria laat de toegevoegde criteria
    // stilzwijgend vallen (gereproduceerd in EanFilterReproTest): de EAN-filter
    // werd genegeerd en elke EAN gaf het eerste effectieve product terug.
    Criteria effective = effectiveCriteria(householdId, null, null, null);
    Criteria combined = new Criteria().andOperator(effective, Criteria.where("ean13").is(ean13));
    // MongoTemplate.findOne geeft T terug (nullable), geen Optional — daarom ofNullable.
    return Optional.ofNullable(mongo.findOne(Query.query(combined), ProductEntity.class))
        .map(ProductEntity::toDomain);
  }

  @Override
  public List<Product> findEffective(
      UUID householdId, String search, String category, Scope scope, int page, int size) {
    Query query = new Query(effectiveCriteria(householdId, search, category, scope));
    query.with(Sort.by(Sort.Direction.ASC, "name"));
    query.with(PageRequest.of(page, size));
    return mongo.find(query, ProductEntity.class).stream().map(ProductEntity::toDomain).toList();
  }

  @Override
  public long countEffective(UUID householdId, String search, String category, Scope scope) {
    return mongo.count(
        Query.query(effectiveCriteria(householdId, search, category, scope)), ProductEntity.class);
  }

  @Override
  public Optional<Product> findGlobalByEan13(String ean13) {
    Query query =
        Query.query(
            new Criteria()
                .andOperator(
                    Criteria.where("scope").is(Scope.GLOBAL.name()),
                    Criteria.where("ean13").is(ean13)));
    return Optional.ofNullable(mongo.findOne(query, ProductEntity.class))
        .map(ProductEntity::toDomain);
  }

  @Override
  public Optional<Product> findById(UUID id) {
    return repo.findById(id.toString()).map(ProductEntity::toDomain);
  }

  @Override
  public List<Product> findPending() {
    return repo.findByScope(Scope.PENDING.name(), PageRequest.of(0, 500)).stream()
        .map(ProductEntity::toDomain)
        .toList();
  }

  /**
   * Effectieve-catalogus-criteria: $or GLOBAL óf (eigen huishouden én HOUSEHOLD/PENDING), plus
   * optionele filters (zoekterm op name/ean13, category, scope). Alle criteria komen in één
   * andOperator-samenstelling — BasicDocument laat geen tweede null-criteria toe.
   */
  private static Criteria effectiveCriteria(
      UUID householdId, String search, String category, Scope scope) {
    List<Criteria> and = new ArrayList<>();
    Criteria own =
        new Criteria()
            .andOperator(
                Criteria.where("ownerHouseholdId").is(householdId),
                new Criteria()
                    .orOperator(
                        Criteria.where("scope").is(Scope.HOUSEHOLD.name()),
                        Criteria.where("scope").is(Scope.PENDING.name())));
    and.add(new Criteria().orOperator(Criteria.where("scope").is(Scope.GLOBAL.name()), own));
    if (search != null && !search.isBlank()) {
      and.add(
          new Criteria()
              .orOperator(
                  Criteria.where("name").regex(search, "i"), Criteria.where("ean13").is(search)));
    }
    if (category != null && !category.isBlank()) {
      and.add(Criteria.where("category").is(category));
    }
    if (scope != null) {
      and.add(Criteria.where("scope").is(scope.name()));
    }
    return and.size() == 1
        ? and.getFirst()
        : new Criteria().andOperator(and.toArray(new Criteria[0]));
  }
}
