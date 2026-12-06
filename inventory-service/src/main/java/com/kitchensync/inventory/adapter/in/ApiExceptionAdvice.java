package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogApiException;
import com.kitchensync.inventory.domain.ForbiddenLocationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Mapt domein-exceptions naar RFC-7807 problem+json met {@code code} + {@code detail} (conventie
 * AGENTS §6; patroon auth-service's ApiExceptionAdvice).
 *
 * <p>Spec §3.3: een item in een verboden opslaglocatie (forbiddenLocations, bv. eieren in de
 * vriezer) → 422 met {@code code: forbidden-location}.
 */
@RestControllerAdvice
public class ApiExceptionAdvice {

  @ExceptionHandler(ForbiddenLocationException.class)
  public ProblemDetail handleForbiddenLocation(ForbiddenLocationException ex) {
    // Spring 7: UNPROCESSABLE_ENTITY is deprecated (RFC 9110-hernoeming) → UNPROCESSABLE_CONTENT;
    // de statuswaarde (422) is ongewijzigd.
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
    problem.setProperty("code", "forbidden-location");
    return problem;
  }

  @ExceptionHandler(CatalogApiException.class)
  public ProblemDetail handleCatalogApi(CatalogApiException ex) {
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
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
    problem.setProperty("code", "not-allowed");
    return problem;
  }
}
