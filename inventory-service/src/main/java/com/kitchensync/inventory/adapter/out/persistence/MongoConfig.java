package com.kitchensync.inventory.adapter.out.persistence;

import org.bson.UuidRepresentation;
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;

/**
 * Mongo-client-config (Boot 4 / Spring Data MongoDB 5.x): de uuid-representation-property is
 * verdwenen en de default is nu UNSPECIFIED — UUIDs (householdId, productId) worden zonder
 * expliciete instelling niet ge-encodeerd ("The uuidRepresentation has not been specified"). Fix:
 * MongoClientSettingsBuilderCustomizer met STANDARD (BSON-UUID binary subtype 4).
 *
 * <p>Daarnaast: §8.29-workaround — de URI-binding van de autoconfig is kapot in Boot 4.1.3 (externe
 * property-bronnen worden genegeerd); {@link MongoClientUriCustomizer} leest de URI uit de
 * Environment en draait vóór deze customizer.
 */
@Configuration
class MongoConfig {

  /**
   * §8.29: URI overschrijven NÁÁ de autoconfig-customizer. De
   * StandardMongoClientSettingsBuilderCustomizer van Boot heeft order 0 (mutable field, default 0)
   * en past daarin de (kapotte) connection-details-URI toe — onze customizer moet er achteraan
   * draaien om die te overschrijven, dus LOWEST_PRECEDENCE.
   */
  @Bean
  @Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE)
  MongoClientSettingsBuilderCustomizer mongoUriCustomizer(Environment environment) {
    return new MongoClientUriCustomizer(environment);
  }

  @Bean
  @Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE)
  MongoClientSettingsBuilderCustomizer uuidRepresentationCustomizer() {
    return builder -> builder.uuidRepresentation(UuidRepresentation.STANDARD);
  }
}
