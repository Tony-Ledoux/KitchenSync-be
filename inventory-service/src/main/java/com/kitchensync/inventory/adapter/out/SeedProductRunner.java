package com.kitchensync.inventory.adapter.out;

import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Seed-runner (fase 3j): laadt {@code seed/global-products.json} als GLOBAL catalogus- producten.
 * Idempotent: bestaande EAN's (findGlobalByEan13) worden overgeslagen.
 *
 * <p>Aan/uit via {@code inventory.seed.enabled} (default false; compose zet {@code
 * SEED_PRODUCTS=true}). Default uit zodat Testcontainers-tests geen seeds krijgen die hun asserts
 * verstoren. Parsing via JsonNode (Boot 4 = Jackson 3: {@code tools. jackson.*}, AGENTS §8.9) —
 * bewust geen databind-records met annotations, de annotation-package-shifting tussen Jackson 2/3
 * is een valkuil.
 */
@Component
@ConditionalOnProperty(name = "inventory.seed.enabled", havingValue = "true")
@Order(10)
public class SeedProductRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(SeedProductRunner.class);
  private static final String SEED_RESOURCE = "seed/global-products.json";

  private final ProductRepository products;

  public SeedProductRunner(ProductRepository products) {
    this.products = products;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    List<JsonNode> seeds = readSeeds();
    int created = 0;
    int skipped = 0;
    for (JsonNode seed : seeds) {
      String ean13 = seed.path("ean13").asString();
      if (products.findGlobalByEan13(ean13).isPresent()) {
        skipped++;
        continue;
      }
      List<StorageRule> rules = new ArrayList<>();
      seed.path("storageRules")
          .forEach(
              r ->
                  rules.add(
                      new StorageRule(
                          StorageLocation.valueOf(r.path("location").asString()),
                          r.path("shelfLifeDays").asInt())));
      List<StorageLocation> forbidden = new ArrayList<>();
      seed.path("forbiddenLocations")
          .forEach(f -> forbidden.add(StorageLocation.valueOf(f.asString())));
      products.save(
          Product.createGlobal(
              UUID.randomUUID(),
              ean13,
              seed.path("name").asString(),
              seed.path("category").asString(),
              seed.path("description").asString(),
              rules,
              java.util.Set.copyOf(forbidden),
              StorageLocation.valueOf(seed.path("defaultLocation").asString())));
      created++;
    }
    log.info("Seed: {} GLOBAL producten geladen, {} overgeslagen (al aanwezig)", created, skipped);
  }

  private List<JsonNode> readSeeds() throws Exception {
    try (InputStream in = getClass().getClassLoader().getResourceAsStream(SEED_RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("Seed-resource ontbreekt: " + SEED_RESOURCE);
      }
      String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      ObjectMapper mapper = new ObjectMapper();
      JsonNode root = mapper.readTree(json);
      List<JsonNode> seeds = new ArrayList<>();
      root.forEach(seeds::add);
      return seeds;
    }
  }
}
