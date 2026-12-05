package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.inventory.domain.ForbiddenLocationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/**
 * Slice 3c — RFC-7807-advice: {@link ForbiddenLocationException} (spec §3.3: item in een verboden
 * opslaglocatie, bv. eieren in de vriezer) wordt een 422 problem+json met code {@code
 * forbidden-location}.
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
}
