package com.kitchensync.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Slice 3g — gateway-predicate-bewaking (valkuil #22: predicate ↔ controller-pad letterlijk
 * vergelijken).
 *
 * <p>Leest het MAIN-application.yml rechtstreeks van schijf (niet via de test-context: de fase-1
 * smoke-test-yml in src/test/resources shadowt dat bestand op de test-classpath — gemeten, dus
 * een @SpringBootTest hier zou lege routes zien). De YamlPropertySourceLoader levert geflakte keys;
 * per route-index halen we id/uri/Path-paten eruit en matchen met dezelfde PathPatternParser als de
 * gateway. Ordering-bewaking: de gateway neemt de EERSTE matchende route, dus /admin/shopping/**
 * moet via de shopping-list-route blijven lopen.
 */
class GatewayRouteTest {

  private static final PathPatternParser PARSER = new PathPatternParser();
  private static final String PREFIX = "spring.cloud.gateway.server.webflux.routes[";

  /** Één route: id, uri en de Path-patronen (al gesplitst op komma's). */
  private record Route(String id, String uri, List<String> paths) {}

  private static List<Route> routes;

  @BeforeAll
  static void loadMainYaml() throws IOException {
    Path mainYaml = Path.of("src", "main", "resources", "application.yml");
    assertThat(Files.exists(mainYaml))
        .as("main-application.yml gevonden vanuit module-basedir (surefire cwd)")
        .isTrue();
    YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
    List<PropertySource<?>> sources = loader.load("gateway-main", new FileSystemResource(mainYaml));
    Map<String, Object> flat = new HashMap<>();
    for (PropertySource<?> source : sources) {
      if (source.getSource() instanceof Map<?, ?> map) {
        map.forEach((k, v) -> flat.put(String.valueOf(k), v));
      }
    }
    // Grove indices verzamelen (routes[0], routes[1], ...).
    TreeSet<Integer> indexes = new TreeSet<>();
    for (String key : flat.keySet()) {
      if (key.startsWith(PREFIX)) {
        int end = key.indexOf(']', PREFIX.length());
        if (end > PREFIX.length()) {
          indexes.add(Integer.parseInt(key.substring(PREFIX.length(), end)));
        }
      }
    }
    routes =
        indexes.stream()
            .map(
                i -> {
                  String base = PREFIX + i + "]";
                  String id = String.valueOf(flat.get(base + ".id"));
                  String uri = String.valueOf(flat.get(base + ".uri"));
                  List<String> paths = new ArrayList<>();
                  for (Map.Entry<String, Object> entry : flat.entrySet()) {
                    // De loader bewaart "- Path=/admin/**" als één CharSequence
                    // "Path=/admin/**" (geen geneste Map, geen geflakte .Path-key —
                    // gemeten). Strip het "Path="-prefix en split op komma's.
                    if (entry.getKey().startsWith(base + ".predicates[")) {
                      String value = String.valueOf(entry.getValue());
                      if (value.startsWith("Path=")) {
                        for (String part : value.substring("Path=".length()).split(",")) {
                          String trimmed = part.trim();
                          if (!trimmed.isEmpty()) {
                            paths.add(trimmed);
                          }
                        }
                      }
                    }
                  }
                  return new Route(id, uri, paths);
                })
            .toList();
    assertThat(routes).as("routes uit main-yml gelezen").isNotEmpty();
  }

  @Test
  void adminRecipesRouteToRecipeService() {
    // Fase 4g: de recipe-admin-route staat VÓÓR inventory-admin (eerste match wint).
    assertThat(uriFor("/admin/submissions/recipes")).contains("recipe-service");
    assertThat(uriFor("/admin/recipes")).contains("recipe-service");
    assertThat(uriFor("/admin/recipes/123")).contains("recipe-service");
  }

  @Test
  void adminSubmissionsStillRoutesToInventory() {
    assertThat(uriFor("/admin/submissions")).contains("inventory-service");
  }

  @Test
  void adminProductsRoutesToInventory() {
    assertThat(uriFor("/admin/products")).contains("inventory-service");
  }

  @Test
  void adminShoppingStillRoutesToShoppingList() {
    // Ordering: de shopping-list-route staat VÓÓR de inventory-admin-route.
    assertThat(uriFor("/admin/shopping/lists")).contains("shopping-list-service");
  }

  @Test
  void adminUsersRouteToAuthService() {
    // Fase 6 (stack-test): /admin/users was onbereikbaar (viel achter inventory-admin
    // /admin/** → 404) — de auth-admin-route moet VÓÓR inventory-admin staan.
    assertThat(uriFor("/admin/users")).contains("auth-service");
    assertThat(uriFor("/admin/users/123/role")).contains("auth-service");
  }

  @Test
  void apiItemsStillRoutesToInventory() {
    assertThat(uriFor("/api/items")).contains("inventory-service");
  }

  @Test
  void apiCatalogStillRoutesToInventory() {
    assertThat(uriFor("/api/catalog/products")).contains("inventory-service");
  }

  @Test
  void allInventoryControllerPathsAreCovered() {
    // Letterlijke controller-paden (Catalog/Item/Waste/Admin-controllers) ↔ predicates.
    List<String> controllerPaths =
        List.of(
            "/api/items",
            "/api/items/123",
            "/api/items/123/discard",
            "/api/catalog/products",
            "/api/catalog/products/8712345678906",
            "/api/catalog/products/123/submit-for-review",
            "/api/catalog/products/123/fork",
            "/api/waste",
            "/api/waste/summary",
            "/admin/submissions",
            "/admin/submissions/products/123/approve",
            "/admin/submissions/products/123/reject",
            "/admin/products");
    assertThat(controllerPaths)
        .allSatisfy(path -> assertThat(uriFor(path)).as("pad %s dekt een route", path).isNotNull());
  }

  @Test
  void allRecipeAdminControllerPathsAreCovered() {
    // Letterlijke controller-paden (RecipeAdminController, slice 4g) ↔ predicates.
    List<String> controllerPaths =
        List.of(
            "/admin/submissions/recipes",
            "/admin/submissions/recipes/123/approve",
            "/admin/submissions/recipes/123/reject",
            "/admin/recipes",
            "/admin/recipes/123");
    assertThat(controllerPaths)
        .allSatisfy(path -> assertThat(uriFor(path)).as("pad %s dekt een route", path).isNotNull());
  }

  // --- Helper: eerste route (config-volgorde) whose Path-predicate matcht ---

  private String uriFor(String path) {
    PathContainer container = PathContainer.parsePath(path);
    return routes.stream()
        .filter(route -> matches(route, container))
        .findFirst()
        .map(Route::uri)
        .orElse(null);
  }

  private boolean matches(Route route, PathContainer container) {
    return route.paths().stream()
        .map(PARSER::parse)
        .anyMatch(pattern -> pattern.matches(container));
  }
}
