package com.kitchensync.inventory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * §8.29-bewaker: de Mongo-client moet de URI uit het compose-env-kanaal (MONGO_URI) of uit de
 * test-Environment bindingen (Testcontainers), nooit uit de yml-default localhost. De kapotte
 * ConfigData-binding mag de client niet meer kapen.
 */
class MongoClientUriCustomizerTest {

  @Test
  void envVarWinsOverYamlDefault() {
    // Compose-pad: MONGO_URI staat in de container-env; de property-binding is kapot (§8.29)
    // en levert in dat geval de localhost-default — die MOET genegeerd worden.
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("spring.data.mongodb.uri", "mongodb://localhost:27017/inventory_db");
    MongoClientUriCustomizer customizer =
        new MongoClientUriCustomizer(environment) {
          @Override
          String uriFromEnvironmentVariable() {
            return "mongodb://mongo:27017/inventory_db";
          }
        };

    MongoClientSettings settings = buildWith(customizer, "mongodb://localhost:27017/default");
    assertThat(settings.getClusterSettings().getHosts())
        .singleElement()
        .satisfies(
            host -> {
              assertThat(host.getHost()).isEqualTo("mongo");
              assertThat(host.getPort()).isEqualTo(27017);
            });
  }

  @Test
  void fallsBackToEnvironmentPropertyWhenEnvVarAbsent() {
    // Testcontainers-pad: geen MONGO_URI-env, maar wél een URI via @DynamicPropertySource.
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("spring.data.mongodb.uri", "mongodb://test-host:27017/test-db");
    MongoClientUriCustomizer customizer =
        new MongoClientUriCustomizer(environment) {
          @Override
          String uriFromEnvironmentVariable() {
            return null;
          }
        };

    MongoClientSettings settings = buildWith(customizer, "mongodb://localhost:27017/default");
    assertThat(settings.getClusterSettings().getHosts())
        .singleElement()
        .satisfies(
            host -> {
              assertThat(host.getHost()).isEqualTo("test-host");
              assertThat(host.getPort()).isEqualTo(27017);
            });
  }

  @Test
  void customizerIsNoOpWithoutEnvVarAndProperty() {
    MockEnvironment environment = new MockEnvironment();
    MongoClientUriCustomizer customizer =
        new MongoClientUriCustomizer(environment) {
          @Override
          String uriFromEnvironmentVariable() {
            return null;
          }
        };

    MongoClientSettings settings = buildWith(customizer, "mongodb://localhost:27017/default");
    assertThat(settings.getClusterSettings().getHosts())
        .singleElement()
        .satisfies(
            host -> {
              assertThat(host.getHost()).isEqualTo("localhost");
              assertThat(host.getPort()).isEqualTo(27017);
            });
  }

  private static MongoClientSettings buildWith(
      MongoClientUriCustomizer customizer, String preAppliedUri) {
    MongoClientSettings.Builder builder =
        MongoClientSettings.builder().applyConnectionString(new ConnectionString(preAppliedUri));
    customizer.customize(builder);
    return builder.build();
  }
}
