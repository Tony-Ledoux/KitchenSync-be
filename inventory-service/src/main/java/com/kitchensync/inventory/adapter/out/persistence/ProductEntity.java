package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.Product;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Mongo-document voor {@code products} (spec §3.3). Bewaarregels als geneste documenten;
 * scope/ownerHouseholdId drijven de effectieve-catalogus-query.
 */
@Document("products")
@CompoundIndexes({
  @CompoundIndex(name = "idx_effective", def = "{'scope': 1, 'ownerHouseholdId': 1}"),
  @CompoundIndex(
      name = "idx_ean_effective",
      def = "{'ean13': 1, 'scope': 1, 'ownerHouseholdId': 1}",
      unique = false)
})
class ProductEntity {

  // Package-private (geen private): test-access via ProductEntityTestAccess (slice 3d).
  @Id String id;

  @Indexed private String ean13;
  private String name;
  private String category;
  private String description;
  private String scope;
  private UUID ownerHouseholdId;
  private UUID submittedByUserId;
  private Instant submittedAt;
  private String rejectionReason;
  private List<StorageRuleDocument> storageRules;
  private Set<String> forbiddenLocations;
  private String defaultLocation;
  private UUID forkedFromProductId;
  // V2 (docs/open-questions-fase4-5.md): allergeen-lookup voor de recepten-API. Oudere
  // documenten missen dit veld → null → lege set in toDomain().
  private List<String> allergens;

  ProductEntity() {}

  static ProductEntity fromDomain(Product product) {
    ProductEntity entity = new ProductEntity();
    entity.id = product.id().toString();
    entity.ean13 = product.ean13();
    entity.name = product.name();
    entity.category = product.category();
    entity.description = product.description();
    entity.scope = product.scope().name();
    entity.ownerHouseholdId = product.ownerHouseholdId();
    entity.submittedByUserId = product.submittedByUserId();
    entity.submittedAt = product.submittedAt();
    entity.rejectionReason = product.rejectionReason();
    entity.storageRules =
        product.storageRules().stream().map(StorageRuleDocument::fromDomain).toList();
    entity.forbiddenLocations =
        product.forbiddenLocations().stream()
            .map(Enum::name)
            .collect(java.util.stream.Collectors.toSet());
    entity.defaultLocation = product.defaultLocation().name();
    entity.forkedFromProductId = product.forkedFromProductId();
    entity.allergens = List.copyOf(product.allergens());
    return entity;
  }

  Product toDomain() {
    return Product.restore(
        UUID.fromString(id),
        ean13,
        name,
        category,
        description,
        com.kitchensync.inventory.domain.Scope.valueOf(scope),
        ownerHouseholdId,
        submittedByUserId,
        submittedAt,
        rejectionReason,
        storageRules.stream().map(StorageRuleDocument::toDomain).toList(),
        forbiddenLocations.stream()
            .map(com.kitchensync.inventory.domain.StorageLocation::valueOf)
            .collect(java.util.stream.Collectors.toSet()),
        com.kitchensync.inventory.domain.StorageLocation.valueOf(defaultLocation),
        forkedFromProductId,
        allergens == null ? java.util.Set.of() : java.util.Set.copyOf(allergens));
  }
}
