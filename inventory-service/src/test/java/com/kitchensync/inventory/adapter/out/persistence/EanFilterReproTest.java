package com.kitchensync.inventory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Debug-repro: findEffectiveByEan13 moet op de EXACTE EAN filteren. Als de orCriteria +
 * addCriteria-combinatie de ean13-criteria laat vallen, komt een willekeurige andere EAN tóch het
 * juiste product terug (dan faalt deze test).
 */
@SpringBootTest
@Testcontainers
class EanFilterReproTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
  }

  @Autowired private ProductRepositoryAdapter products;
  @Autowired private MongoTemplate mongoTemplate;

  private final UUID hh = UUID.randomUUID();

  @BeforeEach
  void seed() {
    mongoTemplate.dropCollection("products");
    Product global =
        Product.createGlobal(
            UUID.randomUUID(),
            "8712345678906",
            "Volle melk",
            "Algemeen",
            null,
            List.of(new StorageRule(StorageLocation.FRIDGE, 5)),
            Set.of(),
            StorageLocation.FRIDGE);
    products.save(global);
  }

  @Test
  void exactEanFilterReturnsOnlyMatchingProduct() {
    // Bestaande EAN → het globale product.
    assertThat(products.findEffectiveByEan13("8712345678906", hh)).isPresent();
    // ANDERE EAN → mag NOTHINGEN teruggeven (de filter moet werken).
    assertThat(products.findEffectiveByEan13("5411188117297", hh)).isEmpty();
  }
}
