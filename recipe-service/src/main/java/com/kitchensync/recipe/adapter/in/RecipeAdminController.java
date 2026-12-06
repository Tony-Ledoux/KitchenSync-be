package com.kitchensync.recipe.adapter.in;

import com.kitchensync.recipe.application.AdminRecipeUseCases;
import com.kitchensync.recipe.application.RecipeDtos.CreateRecipeRequest;
import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-recepten (spec §4.2, slice 4g): submit-queue + approve/reject + directe GLOBAL-aanmaak +
 * GLOBAL wijzigen. ROLE_ADMIN wordt afgedwongen door {@link SecurityConfig} (USER → 403). De
 * gateway-route {@code recipe-admin} staat VÓÓR {@code inventory-admin} (eerste match wint, AGENTS
 * §8.22/#37).
 */
@RestController
@RequestMapping("/admin")
public class RecipeAdminController {

  private final AdminRecipeUseCases useCases;

  public RecipeAdminController(AdminRecipeUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping("/submissions/recipes")
  public List<RecipeResponse> submissions() {
    return useCases.listSubmissions();
  }

  @PostMapping("/submissions/recipes/{id}/approve")
  public RecipeResponse approve(@PathVariable UUID id) {
    return useCases.approve(id);
  }

  @PostMapping("/submissions/recipes/{id}/reject")
  public RecipeResponse reject(@PathVariable UUID id, @RequestBody Map<String, String> body) {
    return useCases.reject(id, body == null ? null : body.get("reason"));
  }

  @PostMapping("/recipes")
  @ResponseStatus(HttpStatus.CREATED)
  public RecipeResponse createGlobal(@RequestBody CreateRecipeRequest request) {
    return useCases.createGlobal(request);
  }

  @PutMapping("/recipes/{id}")
  public RecipeResponse updateGlobal(
      @PathVariable UUID id, @RequestBody CreateRecipeRequest request) {
    return useCases.updateGlobal(id, request);
  }
}
