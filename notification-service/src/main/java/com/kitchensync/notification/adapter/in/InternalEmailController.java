package com.kitchensync.notification.adapter.in;

import com.kitchensync.notification.application.EmailDtos.ExpiringEmailRequest;
import com.kitchensync.notification.application.EmailDtos.InviteEmailRequest;
import com.kitchensync.notification.application.EmailDtos.SubmissionEmailRequest;
import com.kitchensync.notification.application.MailSender;
import com.kitchensync.notification.application.NotificationUseCases;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interne mail-API (spec §4.7, fase 5): POST /internal/emails/expiring (digest), /invite (QR, V11)
 * en /submission (nieuw → ADMIN; afkeuring → submitter). Geen JWT — de guard is {@link
 * InternalSecretFilter} (X-Internal-Secret). Mail-fouten → 502 (best-effort, V12: de aanroeper logt
 * en gaat door; deze service is stateless zonder outbox).
 */
@RestController
@RequestMapping("/internal/emails")
public class InternalEmailController {

  private final NotificationUseCases useCases;

  public InternalEmailController(NotificationUseCases useCases) {
    this.useCases = useCases;
  }

  /** Expiring-digest (inventory-roeper: dagelijkse scheduler, slice 3h-patroon). */
  @PostMapping("/expiring")
  public void expiring(@RequestBody ExpiringEmailRequest request) {
    useCases.sendExpiring(request);
  }

  /** Invite met QR (auth-roeper bij invite-aanmaak). */
  @PostMapping("/invite")
  public void invite(@RequestBody InviteEmailRequest request) {
    useCases.sendInvite(request);
  }

  /** Submission-mail: nieuw → ADMIN; afkeuring → submitter met reden. */
  @PostMapping("/submission")
  public void submission(@RequestBody SubmissionEmailRequest request) {
    useCases.sendSubmission(request);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    problem.setProperty("code", "bad-request");
    return problem;
  }

  @ExceptionHandler(MailSender.MailSendException.class)
  public ProblemDetail handleMailSend(MailSender.MailSendException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Mail verzenden mislukt");
    problem.setProperty("code", "mail-send-failed");
    return problem;
  }
}
