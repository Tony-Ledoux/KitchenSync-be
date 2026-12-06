package com.kitchensync.shoppinglist;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Gedeelde Testcontainers-PostgreSQL (postgres:18, gepind — AGENTS §8.4) voor alle testklassen: één
 * container-instance (lazy static init) i.p.v. één per klasse.
 */
public final class PostgresTestSupport {

  @SuppressWarnings("resource")
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));

  static {
    POSTGRES.start();
  }

  private PostgresTestSupport() {}

  public static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }
}
