package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * Test-access tot de package-private {@link ProductEntity} — GLOBAL-producten aanmaken in API-tests
 * zonder de (nog te bouwen) admin-controller (slice 3g).
 */
public final class ProductEntityTestAccess {

  private ProductEntityTestAccess() {}

  /** Bouwt een GLOBAL-productentity (niet opgeslagen). */
  public static ProductEntity globalEntity(String ean13, String name) {
    Product product =
        Product.createGlobal(
            UUID.randomUUID(),
            ean13,
            name,
            "Algemeen",
            null,
            List.of(new StorageRule(StorageLocation.FRIDGE, 5)),
            Set.of(),
            StorageLocation.FRIDGE);
    return ProductEntity.fromDomain(product);
  }

  /** Slaat een GLOBAL-product op en geeft de id terug. */
  public static UUID saveGlobal(MongoTemplate mongo, String ean13, String name) {
    ProductEntity entity = globalEntity(ean13, name);
    mongo.save(entity);
    return UUID.fromString(entity.id);
  }
}
