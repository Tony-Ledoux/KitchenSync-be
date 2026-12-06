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
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
 * submit-for-review, fork, ratings.
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): de household-context komt uit de {@code X-Household-Id}-
 * header (de gateway heeft die gevalideerd tegen het token-claim); {@link GatewayClaimsFilter} vult
 * de SecurityContext uit de headers + secret. De user-id staat als principal (UUID) in de
 * authenticatie.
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
      HttpServletRequest request) {
    return useCases.listEffective(householdId(request), tag, scope, page, size);
  }

  @GetMapping("/{id}")
  public RecipeResponse getById(@PathVariable UUID id, HttpServletRequest request) {
    return useCases.getDetail(id, householdId(request));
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
      HttpServletRequest request) {
    Set<String> avoid =
        avoidAllergen == null
            ? Set.of()
            : avoidAllergen.stream()
                .map(a -> a.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(a -> !a.isBlank())
                .collect(java.util.stream.Collectors.toSet());
    return availabilityUseCases.available(householdId(request), missingOnly, avoid);
  }

  /**
   * AI-generatie (spec §4.4/§5.3, slice 4f): zonder LLM het bestaande beste recept terug met
   * generatie-metadata (default V4: HTTP 200, geen 409).
   */
  @PostMapping("/generate")
  public GenerateResponse generate(
      @RequestBody(required = false) GenerateRequest request, HttpServletRequest request2) {
    List<String> itemIds =
        request == null || request.itemIds() == null ? List.of() : request.itemIds();
    return generationUseCases.generate(householdId(request2), itemIds);
  }

  /** POST /api/recipes/generate — optionele input: item-IDs uit de voorraad (§4.4). */
  public record GenerateRequest(List<String> itemIds) {}

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public RecipeResponse create(
      @RequestBody CreateRecipeRequest request, HttpServletRequest httpRequest) {
    return useCases.createHousehold(householdId(httpRequest), request);
  }

  @PostMapping("/{id}/submit-for-review")
  public RecipeResponse submitForReview(@PathVariable UUID id, HttpServletRequest request) {
    return useCases.submitForReview(id, householdId(request), userId(request));
  }

  @PostMapping("/{id}/fork")
  @ResponseStatus(HttpStatus.CREATED)
  public RecipeResponse fork(@PathVariable UUID id, HttpServletRequest request) {
    return useCases.fork(id, householdId(request));
  }

  /**
   * Beoordeling (spec §4.4, slice 4e; V1-override dec 2026): elke POST maakt een nieuwe rating-rij
   * (meerdere stems per huishouden) — 200 met de rating + het recept-summary (gemiddelde + aantal
   * over alle rijen).
   */
  @PostMapping("/{id}/ratings")
  public RatingResponse rate(
      @PathVariable UUID id, @RequestBody RateRequest request, HttpServletRequest httpRequest) {
    RatingResult result = ratingUseCases.rate(id, householdId(httpRequest), request);
    return new RatingResponse(
        result.rating().id(),
        result.rating().recipeId(),
        result.rating().householdId(),
        result.rating().score(),
        result.rating().comment(),
        result.summary().averageScore(),
        result.summary().count());
  }

  // --- Helpers (patroon inventory CatalogController; JWT-trust: claims uit headers) ---

  static UUID householdId(HttpServletRequest request) {
    String header = request.getHeader(GatewayClaimsFilter.HOUSEHOLD_ID_HEADER);
    if (header == null || header.isBlank()) {
      throw new RecipeApiException(
          "X-Household-Id header ontbreekt (vereist voor /api-endpoints)",
          RecipeApiException.Code.HOUSEHOLD_REQUIRED,
          400);
    }
    try {
      return UUID.fromString(header.trim());
    } catch (IllegalArgumentException e) {
      throw new RecipeApiException(
          "X-Household-Id is geen geldige UUID", RecipeApiException.Code.HOUSEHOLD_INVALID, 400);
    }
  }

  /** User-id uit de SecurityContext (GatewayClaimsFilter zet de UUID als principal). */
  static UUID userId(HttpServletRequest request) {
    Object principal =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication()
            .getPrincipal();
    if (principal instanceof UUID uuid) {
      return uuid;
    }
    throw new RecipeApiException(
        "Geen geldige user-context", RecipeApiException.Code.FORBIDDEN, 403);
  }
}
