package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.AuthUseCases.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Mapt domein-exceptions naar RFC-7807 problem+json met code + detail. */
@RestControllerAdvice
public class ApiExceptionAdvice {

  @ExceptionHandler(ApiException.class)
  public ProblemDetail handle(ApiException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(ex.status()), ex.getMessage());
    problem.setProperty("code", ex.code().name());
    // Extra probleem-content (bijv. de huishouden-lijst bij selectie-nodig).
    ex.data().forEach(problem::setProperty);
    return problem;
  }
}
