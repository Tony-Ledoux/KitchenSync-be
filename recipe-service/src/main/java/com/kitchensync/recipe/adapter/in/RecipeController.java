package com.kitchensync.recipe.adapter.in;

import com.kitchensync.recipe.application.AvailabilityDtos.AvailablePage;
import com.kitchensync.recipe.application.AvailabilityDtos.GenerateResponse;
import com.kitchensync.recipe.application.RatingUseCases;
import com.kitchensync.recipe.application.RatingUseCases.RateRequest;
import com.kitchensync.recipe.application.RatingUseCases.RatingResponse;
import com.kitchensync.recipe.application.RatingUseCases.RatingResult;
import com.kitchensync.recipe.application.RecipeApiException;
import com.kitchensync.recipe.application.RecipeAvailabilityUseCases;
import com.kitchensync.recipe.application.RecipeDtos.CreateRecipeRequest;
import com.kitchensync.recipe.application.RecipeDtos.RecipePage;
import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import com.kitchensync.recipe.application.RecipeGenerationUseCases;
import com.kitchensync.recipe.application.RecipeUseCases;
import com.kitchensync.recipe.domain.Scope;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recepten-API (spec §4.4): GET list/detail (incl. rating-gemiddelde), POST handmatig,
 * submit-for-review, fork. De household-context komt uit de gevalideerde token-claims (hh) — {@link
 * HouseholdContextFilter} heeft X-Household-Id ↔ hh al gevalideerd (slice 4c).
 *
 * <p>NB: {@code @AuthenticationPrincipal} levert de <em>principal</em> (het {@link Jwt}-object),
 * niet de {@code JwtAuthenticationToken} (AGENTS §8.34).
 */
@RestController
@RequestMapping("/api/recipes")
public class RecipeController {

  private final RecipeUseCases useCases;
  private final RatingUseCases ratingUseCases;
  private final RecipeAvailabilityUseCases availabilityUseCases;
  private final RecipeGenerationUseCases generationUseCases;

  public RecipeController(
      RecipeUseCases useCases,
      RatingUseCases ratingUseCases,
      RecipeAvailabilityUseCases availabilityUseCases,
      RecipeGenerationUseCases generationUseCases) {
    this.useCases = useCases;
    this.ratingUseCases = ratingUseCases;
    this.availabilityUseCases = availabilityUseCases;
    this.generationUseCases = generationUseCases;
  }

  @GetMapping
  public RecipePage list(
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) Scope scope,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @AuthenticationPrincipal Jwt jwt) {
    return useCases.listEffective(householdId(jwt), tag, scope, page, size);
  }

  @GetMapping("/{id}")
  public RecipeResponse getById(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
    return useCases.getDetail(id, householdId(jwt));
  }

  /**
   * Beschikbare recepten t.o.v. de huidige voorraad (spec §4.4, slice 4f): rule-based
   * coverage-scoring (default V3) + optioneel allergeen-filter (V2). {@code missingOnly=true} →
   * alleen recepten zonder missende ingredienten.
   */
  @GetMapping("/available")
  public AvailablePage available(
      @RequestParam(defaultValue = "false") boolean missingOnly,
      @RequestParam(name = "avoidAllergen", required = false) List<String> avoidAllergen,
      @AuthenticationPrincipal Jwt jwt) {
    Set<String> avoid =
        avoidAllergen == null
            ? Set.of()
            : avoidAllergen.stream()
                .map(a -> a.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(a -> !a.isBlank())
                .collect(java.util.stream.Collectors.toSet());
    return availabilityUseCases.available(householdId(jwt), missingOnly, avoid);
  }

  /**
   * AI-generatie (spec §4.4/§5.3, slice 4f): zonder LLM het bestaande beste recept terug met
   * generatie-metadata (default V4: HTTP 200, geen 409).
   */
  @PostMapping("/generate")
  public GenerateResponse generate(
      @RequestBody(required = false) GenerateRequest request, @AuthenticationPrincipal Jwt jwt) {
    List<String> itemIds =
        request == null || request.itemIds() == null ? List.of() : request.itemIds();
    return generationUseCases.generate(householdId(jwt), itemIds);
  }

  /** POST /api/recipes/generate — optionele input: item-IDs uit de voorraad (§4.4). */
  public record GenerateRequest(List<String> itemIds) {}

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public RecipeResponse create(
      @RequestBody CreateRecipeRequest request, @AuthenticationPrincipal Jwt jwt) {
    return useCases.createHousehold(householdId(jwt), request);
  }

  @PostMapping("/{id}/submit-for-review")
  public RecipeResponse submitForReview(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
    return useCases.submitForReview(id, householdId(jwt), userId(jwt));
  }

  @PostMapping("/{id}/fork")
  @ResponseStatus(HttpStatus.CREATED)
  public RecipeResponse fork(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
    return useCases.fork(id, householdId(jwt));
  }

  /**
   * Beoordeling (spec §4.4, slice 4e): upsert per huishouden (gebruikersbeslissing V1) — 200 met de
   * rating + het bijgewerkte recept-summary (gemiddelde + aantal).
   */
  @PostMapping("/{id}/ratings")
  public RatingResponse rate(
      @PathVariable UUID id, @RequestBody RateRequest request, @AuthenticationPrincipal Jwt jwt) {
    RatingResult result = ratingUseCases.rate(id, householdId(jwt), request);
    return new RatingResponse(
        result.rating().id(),
        result.rating().recipeId(),
        result.rating().householdId(),
        result.rating().score(),
        result.rating().comment(),
        result.summary().averageScore(),
        result.summary().count());
  }

  // --- Helpers (patroon inventory CatalogController) ---

  static UUID householdId(Jwt jwt) {
    String hh = jwt.getClaimAsString("hh");
    if (hh == null || hh.isBlank()) {
      throw new RecipeApiException(
          "Token heeft geen huishouden-claim", RecipeApiException.Code.FORBIDDEN, 403);
    }
    return UUID.fromString(hh);
  }

  static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
