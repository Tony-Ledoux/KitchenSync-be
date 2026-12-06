package com.kitchensync.recipe;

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

/**
 * Slice 4b: het schema komt uit Flyway-migraties (prod: ddl-auto validate). Deze test bewijst dat
 * V1 alle tabellen uit spec §3.4 aanmaakt met de verwachte kolommen, zodat entity-mapping en
 * migratie niet uit elkaar lopen.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class FlywaySchemaTest {

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
  }

  @Autowired private DataSource dataSource;

  /** Alle tabellen uit spec §3.4 (Recipe-context). */
  private static final List<String> EXPECTED_TABLES =
      List.of("recipes", "recipe_ingredients", "recipe_tags", "ratings");

  @Test
  void v1MigrationCreatesAllContextTables() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      for (String table : EXPECTED_TABLES) {
        assertThat(tableExists(conn, table)).as("tabel %s bestaat na Flyway V1", table).isTrue();
      }
    }
  }

  @Test
  void recipesTableHasExpectedColumns() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      assertThat(columnsOf(conn, "recipes"))
          .containsExactlyInAnyOrder(
              "id",
              "name",
              "description",
              "servings",
              "is_ai_generated",
              "scope",
              "owner_household_id",
              "submitted_by_user_id",
              "submitted_at",
              "rejection_reason",
              "forked_from_recipe_id");
    }
  }

  @Test
  void recipeIngredientsTableHasExpectedColumns() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      assertThat(columnsOf(conn, "recipe_ingredients"))
          .containsExactlyInAnyOrder("recipe_id", "product_ean13", "quantity", "unit");
    }
  }

  @Test
  void ratingsTableHasExpectedColumns() throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      assertThat(columnsOf(conn, "ratings"))
          .containsExactlyInAnyOrder("id", "recipe_id", "household_id", "score", "comment");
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
