package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.inventory.application.CatalogApiException;
import com.kitchensync.inventory.domain.ForbiddenLocationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/**
 * Slice 3c/3d — RFC-7807-advice: {@link ForbiddenLocationException} (spec §3.3: item in een
 * verboden opslaglocatie, bv. eieren in de vriezer) wordt een 422 problem+json met code {@code
 * forbidden-location}; {@link CatalogApiException} mapt naar zijn eigen status + wire-code.
 */
class ApiExceptionAdviceTest {

  private final ApiExceptionAdvice advice = new ApiExceptionAdvice();

  @Test
  void forbiddenLocationMapsTo422Problem() {
    ForbiddenLocationException ex =
        new ForbiddenLocationException("Eieren mogen nooit in de VRIJZER");

    ProblemDetail problem = advice.handleForbiddenLocation(ex);

    assertThat(problem.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT.value());
    assertThat(problem.getDetail()).isEqualTo("Eieren mogen nooit in de VRIJZER");
    assertThat(problem.getProperties()).containsEntry("code", "forbidden-location");
    // type laat Spring 7 null (de serializer voert about:blank in op de wire); geen assertion.
  }

  @Test
  void catalogApiExceptionMapsToItsStatusAndWireCode() {
    CatalogApiException ex =
        new CatalogApiException("EAN bestaat al", CatalogApiException.Code.DUPLICATE_EAN, 409);

    ProblemDetail problem = advice.handleCatalogApi(ex);

    assertThat(problem.getStatus()).isEqualTo(409);
    assertThat(problem.getDetail()).isEqualTo("EAN bestaat al");
    assertThat(problem.getProperties()).containsEntry("code", "duplicate-ean");
  }

  @Test
  void illegalArgumentMapsTo400() {
    ProblemDetail problem =
        advice.handleIllegalArgument(new IllegalArgumentException("name is verplicht"));

    assertThat(problem.getStatus()).isEqualTo(400);
    assertThat(problem.getProperties()).containsEntry("code", "bad-request");
  }

  @Test
  void illegalStateMapsTo422() {
    ProblemDetail problem =
        advice.handleIllegalState(
            new IllegalStateException("Alleen GLOBAL producten kunnen geforkt worden"));

    assertThat(problem.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT.value());
    assertThat(problem.getProperties()).containsEntry("code", "not-allowed");
  }
}
