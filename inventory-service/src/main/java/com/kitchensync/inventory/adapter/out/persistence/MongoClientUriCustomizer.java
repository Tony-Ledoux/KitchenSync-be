package com.kitchensync.inventory.adapter.out.persistence;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.core.env.Environment;

/**
 * §8.29-workaround (gemeten bug in Boot 4.1.3): de ConfigData-binding van {@code
 * spring.data.mongodb.*} negeert ALLE externe property-bronnen (-D, --args, env,
 * SPRING_APPLICATION_JSON, externe config-locaties) en bindt alleen de yml-placeholder-default
 * (localhost). De autoconfig bouwt de MongoClientSettings daarom met de default-URI.
 *
 * <p>Deze customizer volgt het env-var-kanaal RECHTstreeks (hetzelfde patroon als {@code
 * PRODUCT_SERVICE_BASEURL} → {@code @Value} → WebClient, alleen hier in de driver- settings):
 * compose zet {@code MONGO_URI} en die wordt hier gelezen via {@link System#getenv} — geen
 * tussenkomst van de kapotte property-binding. Alleen wanneer de env-var ontbreekt
 * (Testcontainers-tests: URI komt uit {@code @DynamicPropertySource}) valt dit terug op de property
 * uit de Environment. Zonder beide is dit een no-op.
 *
 * <p>Order: LOWEST_PRECEDENCE (MongoConfig) zodat deze NÁÁ de autoconfig-customizer draait — die
 * (order 0) past de kapotte connection-details-URI toe en moet dus overschreven worden;
 * MongoClientFactorySupport past alle customizers in volgorde toe.
 */
class MongoClientUriCustomizer implements MongoClientSettingsBuilderCustomizer {

  /** Naam van de env-var die docker-compose zet (zie docker-compose.yml inventory-service). */
  static final String ENV_URI = "MONGO_URI";

  private final Environment environment;

  MongoClientUriCustomizer(Environment environment) {
    this.environment = environment;
  }

  @Override
  public void customize(MongoClientSettings.Builder builder) {
    String uri = uriFromEnvironmentVariable();
    if (uri == null || uri.isBlank()) {
      // Testcontainers-pad: geen env-var, maar wél een URI-property in de test-Environment.
      uri = environment.getProperty("spring.data.mongodb.uri");
    }
    if (uri == null || uri.isBlank()) {
      return;
    }
    builder.applyConnectionString(new ConnectionString(uri));
  }

  /** Package-private voor de test: env-var-wraak (System.getenv is lastig te mocken). */
  String uriFromEnvironmentVariable() {
    return System.getenv(ENV_URI);
  }
}
