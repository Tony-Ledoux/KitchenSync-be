package com.kitchensync.menu;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Schema == entity-mapping (patroon recipe FlywaySchemaTest): de Flyway-migratie V1__init_menu.sql
 * moet alle entiteiten dekken; ddl-auto validate faalt al bij context-load als het niet klopt.
 */
@SpringBootTest
class FlywaySchemaTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
  }

  @Autowired private DataSource dataSource;

  @Test
  void flywayMigratedSchemaHasAllTables() {
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    Integer menuTables =
        jdbc.queryForObject(
            "select count(*) from information_schema.tables where table_schema = database() and"
                + " table_name in ('menus','menu_items')",
            Integer.class);
    assertThat(menuTables).isEqualTo(2);
  }

  @Test
  void menuItemsForeignKeyCascades() {
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    Integer fk =
        jdbc.queryForObject(
            """
            select count(*) from information_schema.referential_constraints rc
            join information_schema.key_column_usage k on rc.constraint_name = k.constraint_name
            where k.table_name = 'menu_items' and rc.delete_rule = 'CASCADE'
            """,
            Integer.class);
    assertThat(fk).isEqualTo(1);
  }
}
