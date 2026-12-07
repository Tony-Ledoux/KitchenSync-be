package com.kitchensync.notification.adapter.in;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * RFC-7807-probleemresponzen voor notification-service (fase 6, stack-test-bevinding): zonder deze
 * advice valt een unmatched pad terug op de Spring-Boot-whitelabel-errorpage (text/html) — een
 * API-client verwacht problem+json. Notification heeft geen security-chain (stateless; alleen de
 * InternalSecretFilter op /internal/**), dus een unmatched pad (bv. /onbekend) bereikt de
 * dispatcher en valt buiten de secret-guard.
 *
 * <p>De /internal/**-paden zelf blijven door de InternalSecretFilter bewaakt (404 zonder geldige
 * secret) — deze advice vangt alleen wat de filter niet dekt.
 */
@RestControllerAdvice
public class NotificationErrorAdvice {

  @ExceptionHandler(NoResourceFoundException.class)
  public ProblemDetail handleNoResource(NoResourceFoundException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Pad niet gevonden");
    problem.setProperty("code", "not-found");
    return problem;
  }

  @ExceptionHandler(NoHandlerFoundException.class)
  public ProblemDetail handleNoHandler(NoHandlerFoundException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Pad niet gevonden");
    problem.setProperty("code", "not-found");
    return problem;
  }
}
