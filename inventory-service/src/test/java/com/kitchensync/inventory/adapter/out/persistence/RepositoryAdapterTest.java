package com.kitchensync.inventory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.inventory.domain.DiscardHistoryRepository;
import com.kitchensync.inventory.domain.DiscardReason;
import com.kitchensync.inventory.domain.DiscardedItem;
import com.kitchensync.inventory.domain.Item;
import com.kitchensync.inventory.domain.ItemRepository;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.Scope;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
 * Integratietest voor inventory-persistentie op echte MongoDB (Testcontainers, mongo:8.0 gepind).
 * Bewijst: roundtrip, effectieve-catalogus-query (GLOBAL + eigen), tenant-isolatie en
 * expiring-detectie. UUID-representation staat in de test-config (uuid-representation: standard).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
class RepositoryAdapterTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  @DynamicPropertySource
  static void mongoProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
  }

  @Autowired private MongoTemplate mongoTemplate;

  @Autowired private ProductRepository products;
  @Autowired private ItemRepository items;
  @Autowired private DiscardHistoryRepository discardHistory;

  private UUID householdA;
  private UUID householdB;

  @BeforeEach
  void seed() {
    householdA = UUID.randomUUID();
    householdB = UUID.randomUUID();
    // De container wordt gedeeld over de suite; geen @Transactional-rollback bij Mongo.
    // Elke test begint met een lege database (alle collecties van de app).
    mongoTemplate.dropCollection("products");
    mongoTemplate.dropCollection("items");
    mongoTemplate.dropCollection("discard_history");
  }

  // --- Helpers ---

  private Product globalProduct(String ean, String name) {
    return Product.createGlobal(
        UUID.randomUUID(),
        ean,
        name,
        "Algemeen",
        null,
        List.of(new StorageRule(StorageLocation.FRIDGE, 5)),
        java.util.Set.of(),
        StorageLocation.FRIDGE);
  }

  private Product householdProduct(UUID householdId, String ean, String name) {
    return Product.createHousehold(
        UUID.randomUUID(),
        householdId,
        ean,
        name,
        "Prive",
        null,
        List.of(new StorageRule(StorageLocation.FRIDGE, 3)),
        java.util.Set.of(),
        StorageLocation.FRIDGE);
  }

  private Item itemIn(UUID householdId, Product product, StorageLocation location) {
    return Item.create(
        UUID.randomUUID(),
        householdId,
        product,
        BigDecimal.ONE,
        "st",
        location,
        LocalDate.of(2026, 12, 5));
  }

  // --- Product: roundtrip ---

  @Test
  void productRoundTripsThroughDatabase() {
    Product saved = products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));

    Product loaded = products.findById(saved.id()).orElseThrow();
    assertThat(loaded.ean13()).isEqualTo("5411188117297");
    assertThat(loaded.name()).isEqualTo("Kipfilet");
    assertThat(loaded.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(loaded.ownerHouseholdId()).isEqualTo(householdA);
    assertThat(loaded.storageRules()).hasSize(1);
    assertThat(loaded.storageRules().getFirst().shelfLifeDays()).isEqualTo(3);
  }

  // --- Product: effectieve catalogus (spec §3.3) ---

  @Test
  void effectiveCatalogueContainsGlobalAndOwnHouseholdButNotOthers() {
    products.save(globalProduct("8712345678906", "Volle melk"));
    products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));
    products.save(householdProduct(householdB, "5411188112345", "Eieren"));

    List<Product> forA = products.findEffective(householdA, null, null, null, 0, 50);

    assertThat(forA).extracting(Product::name).containsExactlyInAnyOrder("Volle melk", "Kipfilet");
    assertThat(products.countEffective(householdA, null, null, null)).isEqualTo(2);
  }

  @Test
  void pendingOfOwnHouseholdIsEffectiveForThatHousehold() {
    Product pending =
        householdProduct(householdA, "5411188199999", "Specerijenmix")
            .submitForReview(UUID.randomUUID());
    products.save(pending);

    assertThat(products.findEffective(householdA, null, null, null, 0, 50))
        .extracting(Product::name)
        .contains("Specerijenmix");
    assertThat(products.findEffective(householdB, null, null, null, 0, 50))
        .extracting(Product::name)
        .doesNotContain("Specerijenmix");
  }

  @Test
  void eanLookupIsScopedToEffectiveCatalogue() {
    products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));

    assertThat(products.findEffectiveByEan13("5411188117297", householdA)).isPresent();
    assertThat(products.findEffectiveByEan13("5411188117297", householdB)).isEmpty();
  }

  @Test
  void forkPersistsWithoutEanAndKeepsOrigin() {
    Product global = products.save(globalProduct("8712345678906", "Volle melk"));
    Product fork = products.save(Product.fork(UUID.randomUUID(), global, householdA));

    Product loaded = products.findById(fork.id()).orElseThrow();
    assertThat(loaded.ean13()).isNull();
    assertThat(loaded.forkedFromProductId()).isEqualTo(global.id());
    assertThat(loaded.scope()).isEqualTo(Scope.HOUSEHOLD);
    assertThat(loaded.ownerHouseholdId()).isEqualTo(householdA);
  }

  @Test
  void searchFilterMatchesNameOrEan() {
    products.save(globalProduct("8712345678906", "Volle melk"));
    products.save(globalProduct("8712123456789", "Halvarre melk"));

    assertThat(products.findEffective(householdA, "melk", null, null, 0, 50)).hasSize(2);
    assertThat(products.findEffective(householdA, "8712123456789", null, null, 0, 50))
        .singleElement()
        .extracting(Product::name)
        .isEqualTo("Halvarre melk");
  }

  @Test
  void pendingQueueForAdminReturnsAllPending() {
    products.save(
        householdProduct(householdA, "5411188117297", "Kipfilet")
            .submitForReview(UUID.randomUUID()));
    products.save(
        householdProduct(householdB, "5411188112345", "Eieren").submitForReview(UUID.randomUUID()));
    products.save(globalProduct("8712345678906", "Volle melk"));

    assertThat(products.findPending()).hasSize(2);
  }

  // --- Item: roundtrip + tenant-isolatie ---

  @Test
  void itemRoundTripsThroughDatabase() {
    Product product = products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));
    Item saved = items.save(itemIn(householdA, product, StorageLocation.FRIDGE));

    Item loaded = items.findByIdAndHouseholdId(saved.id(), householdA).orElseThrow();
    assertThat(loaded.productId()).isEqualTo(product.id());
    assertThat(loaded.quantity()).isEqualByComparingTo(BigDecimal.ONE);
    assertThat(loaded.location()).isEqualTo(StorageLocation.FRIDGE);
    assertThat(loaded.expiryDate()).isEqualTo(LocalDate.of(2026, 12, 8)); // +3d
  }

  @Test
  void itemLookupCannotCrossHousehold() {
    Product product = products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));
    Item saved = items.save(itemIn(householdA, product, StorageLocation.FRIDGE));

    assertThat(items.findByIdAndHouseholdId(saved.id(), householdB)).isEmpty();
  }

  @Test
  void inUseListFiltersByHouseholdAndLocation() {
    Product product = products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));
    items.save(itemIn(householdA, product, StorageLocation.FRIDGE));
    items.save(itemIn(householdA, product, StorageLocation.PANTRY));
    items.save(itemIn(householdB, product, StorageLocation.FRIDGE));

    assertThat(items.findInUse(householdA, StorageLocation.FRIDGE, null))
        .singleElement()
        .extracting(Item::householdId)
        .isEqualTo(householdA);
    assertThat(items.findInUse(householdA, null, null)).hasSize(2);
  }

  @Test
  void expiringWithinFindsItemsExpiringInsideWindow() {
    Product quick = householdProduct(householdA, "5411188117297", "Kipfilet");
    Product slow =
        Product.createHousehold(
            UUID.randomUUID(),
            householdA,
            "5411188199999",
            "Wilgenrood",
            "Vlees",
            null,
            List.of(new StorageRule(StorageLocation.FRIDGE, 30)),
            java.util.Set.of(),
            StorageLocation.FRIDGE);
    products.save(quick);
    products.save(slow);

    // Added 2026-12-05: kipfilet expiry 12-08 (+3d), wilgenrood expiry 01-04 (+30d).
    items.save(itemIn(householdA, quick, StorageLocation.FRIDGE));
    items.save(itemIn(householdA, slow, StorageLocation.FRIDGE));

    List<Item> expiringSoon = items.findExpiringWithin(3);
    assertThat(expiringSoon)
        .extracting(Item::name)
        .contains("Kipfilet")
        .doesNotContain("Wilgenrood");
  }

  @Test
  void findAllInUseSpansHouseholdsForInternalApi() {
    Product product = products.save(householdProduct(householdA, "5411188117297", "Kipfilet"));
    items.save(itemIn(householdA, product, StorageLocation.FRIDGE));
    items.save(itemIn(householdB, product, StorageLocation.FRIDGE));

    assertThat(items.findAllInUse()).hasSize(2);
  }

  // --- DiscardHistory ---

  @Test
  void discardHistoryRoundTripsAndFiltersByHousehold() {
    Instant now = Instant.parse("2026-12-05T10:00:00Z");
    discardHistory.save(
        new DiscardedItem(
            UUID.randomUUID(),
            householdA,
            null,
            "Kipfilet",
            BigDecimal.valueOf(0.5),
            "kg",
            DiscardReason.EXPIRED,
            now));
    discardHistory.save(
        new DiscardedItem(
            UUID.randomUUID(),
            householdB,
            null,
            "Eieren",
            BigDecimal.valueOf(2),
            "st",
            DiscardReason.SPOILED,
            now));

    List<DiscardedItem> forA = discardHistory.findByHouseholdId(householdA, null, null);
    assertThat(forA).singleElement().extracting(DiscardedItem::name).isEqualTo("Kipfilet");
    assertThat(discardHistory.findByHouseholdIdSince(householdA, now.minusSeconds(60))).hasSize(1);
    assertThat(discardHistory.findByHouseholdIdSince(householdA, now.plusSeconds(60))).isEmpty();
  }
}
