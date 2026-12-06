package com.kitchensync.recipe.adapter.in;

import com.kitchensync.recipe.application.RatingUseCases;
import com.kitchensync.recipe.application.RatingUseCases.RateRequest;
import com.kitchensync.recipe.application.RatingUseCases.RatingResponse;
import com.kitchensync.recipe.application.RatingUseCases.RatingResult;
import com.kitchensync.recipe.application.RecipeApiException;
import com.kitchensync.recipe.application.RecipeDtos.CreateRecipeRequest;
import com.kitchensync.recipe.application.RecipeDtos.RecipePage;
import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import com.kitchensync.recipe.application.RecipeUseCases;
import com.kitchensync.recipe.domain.Scope;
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

  public RecipeController(RecipeUseCases useCases, RatingUseCases ratingUseCases) {
    this.useCases = useCases;
    this.ratingUseCases = ratingUseCases;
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
