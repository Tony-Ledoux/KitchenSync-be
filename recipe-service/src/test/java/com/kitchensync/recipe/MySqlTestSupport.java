package com.kitchensync.recipe;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Gedeelde Testcontainers-MySQL (mysql:8.4, gepind — AGENTS §8.4) voor alle testklassen: één
 * container-instance (lazy static init) i.p.v. één per klasse — MySQL-start duurt lang en de
 * Spring-testcontext wordt overal hergebruikt (zelfde datasource-props).
 *
 * <p>De JDBC-URL krijgt expliciet {@code allowPublicKeyRetrieval=true&useSSL=false} (mysql-
 * connector-j 9+ tegen caching_sha2_password over unencrypted TCP) + {@code serverTimezone=UTC}
 * (identiek aan de prod-url in application.yml).
 */
public final class MySqlTestSupport {

  @SuppressWarnings("resource")
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"));

  static {
    MYSQL.start();
  }

  private MySqlTestSupport() {}

  public static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    String base = MYSQL.getJdbcUrl();
    String joiner = base.contains("?") ? "&" : "?";
    registry.add(
        "spring.datasource.url",
        () -> base + joiner + "useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
    registry.add("spring.datasource.username", MYSQL::getUsername);
    registry.add("spring.datasource.password", MYSQL::getPassword);
  }
}
