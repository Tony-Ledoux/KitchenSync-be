package com.kitchensync.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Fase 2a: het schema komt uit Flyway-migraties (prod: ddl-auto validate). Deze test bewijst dat V1
 * alle tabellen uit spec §3.2 aanmaakt met de verwachte kolommen, zodat entity-mapping en migratie
 * niet uit elkaar lopen.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class FlywaySchemaTest {

  @SuppressWarnings("resource")
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired private DataSource dataSource;

  /** Alle tabellen uit spec §3.2 (Identity & Household). */
  private static final List<String> EXPECTED_TABLES =
      List.of(
          "users", "households", "user_households", "invites", "dependents", "member_preferences");

  @Test
  void v1MigrationCreatesAllContextTables() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      for (String table : EXPECTED_TABLES) {
        assertThat(tableExists(conn, table)).as("tabel %s bestaat na Flyway V1", table).isTrue();
      }
    }
  }

  @Test
  void usersTableHasExpectedColumns() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      assertThat(columnsOf(conn, "users"))
          .containsExactlyInAnyOrder(
              "id", "email", "password_hash", "display_name", "global_role", "created_at");
    }
  }

  @Test
  void invitesTableHasExpectedColumns() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      assertThat(columnsOf(conn, "invites"))
          .contains("token", "household_id", "email", "role", "created_by", "status", "expires_at");
    }
  }

  private static boolean tableExists(Connection conn, String table) throws Exception {
    DatabaseMetaData meta = conn.getMetaData();
    try (ResultSet rs = meta.getTables(conn.getCatalog(), null, table, new String[] {"TABLE"})) {
      return rs.next();
    }
  }

  private static List<String> columnsOf(Connection conn, String table) throws Exception {
    DatabaseMetaData meta = conn.getMetaData();
    try (ResultSet rs = meta.getColumns(conn.getCatalog(), null, table, null)) {
      List<String> columns = new java.util.ArrayList<>();
      while (rs.next()) {
        columns.add(rs.getString("COLUMN_NAME").toLowerCase());
      }
      return columns;
    }
  }
}
