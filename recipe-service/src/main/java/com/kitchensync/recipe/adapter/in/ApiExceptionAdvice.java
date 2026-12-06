package com.kitchensync.recipe.adapter.in;

import com.kitchensync.recipe.application.RecipeApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Mapt domein-exceptions naar RFC-7807 problem+json met {@code code} + {@code detail} (conventie
 * AGENTS §6; patroon inventory slice 3c). Invalid input (IllegalArgumentException → 400) en
 * ongeldige statusovergangen (IllegalStateException → 422 not-allowed) dekken de domein-grenzen;
 * {@link RecipeApiException} brengt eigen status + code (slice 4d).
 */
@RestControllerAdvice
public class ApiExceptionAdvice {

  @ExceptionHandler(RecipeApiException.class)
  public ProblemDetail handleRecipeApi(RecipeApiException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(ex.status()), ex.getMessage());
    problem.setProperty("code", ex.code().wire());
    return problem;
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    problem.setProperty("code", "bad-request");
    return problem;
  }

  @ExceptionHandler(IllegalStateException.class)
  public ProblemDetail handleIllegalState(IllegalStateException ex) {
    // Spring 7: UNPROCESSABLE_ENTITY is deprecated (RFC 9110-hernoeming) → UNPROCESSABLE_CONTENT.
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
    problem.setProperty("code", "not-allowed");
    return problem;
  }
}
