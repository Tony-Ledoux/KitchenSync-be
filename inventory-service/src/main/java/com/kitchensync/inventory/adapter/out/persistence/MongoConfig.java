package com.kitchensync.inventory.adapter.out.persistence;

import org.bson.UuidRepresentation;
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Mongo-client-config (Boot 4 / Spring Data MongoDB 5.x): de uuid-representation-property is
 * verdwenen en de default is nu UNSPECIFIED — UUIDs (householdId, productId) worden zonder
 * expliciete instelling niet ge-encodeerd ("The uuidRepresentation has not been specified"). Fix:
 * MongoClientSettingsBuilderCustomizer met STANDARD (BSON-UUID binary subtype 4).
 */
@Configuration
class MongoConfig {

  @Bean
  MongoClientSettingsBuilderCustomizer uuidRepresentationCustomizer() {
    return builder -> builder.uuidRepresentation(UuidRepresentation.STANDARD);
  }
}
