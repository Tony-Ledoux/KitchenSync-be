package com.kitchensync.recipe.adapter.out.clients;

import com.kitchensync.recipe.application.SubmissionMailer;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Submission-notificaties via notification-service (fase 5, V12): POST /internal/emails/submission
 * met X-Internal-Secret. Best-effort: een mail-fout wordt gelogd en blokkeert de admin-flow NIET
 * (de submit-queue blijft juist; de admin ziet de wijziging in /admin/submissions).
 *
 * <p>Actief alleen met {@code recipe.clients.notification.enabled=true} (compose zet dat;
 * test-context keeps dit uit — geen outbound calls in tests). Implementeert het application-laag-
 * port {@link com.kitchensync.recipe.application.SubmissionMailer} (ArchUnit: application kent
 * adapter niet).
 */
@Component
@ConditionalOnProperty(name = "recipe.clients.notification.enabled", havingValue = "true")
public class NotificationSubmissionMailer implements SubmissionMailer {

  private static final Logger log = LoggerFactory.getLogger(NotificationSubmissionMailer.class);

  private final WebClient notificationWebClient;
  private final String internalSecret;

  public NotificationSubmissionMailer(
      WebClient notificationWebClient,
      @Value("${recipe.clients.notification.internal-secret:}") String internalSecret) {
    this.notificationWebClient = notificationWebClient;
    this.internalSecret = internalSecret;
  }

  /** Nieuwe PENDING submit → notify ADMIN ("bekijk in admin"). */
  @Override
  public void notifyNewSubmission(String entryName) {
    send("ADMIN_PLACEHOLDER", "NEW_SUBMISSION", entryName, null);
  }

  /**
   * Afkeuring → notify submitter met reden (de submitter-email is een PLACEHOLDER — zie de
   * class-javadoc; een echte resolutie user-id→email komt in fase 6, spec zwijgt erover).
   */
  @Override
  public void notifyRejection(UUID submitterUserId, String entryName, String reason) {
    send(
        submitterUserId == null ? "SUBMITTER_PLACEHOLDER" : submitterUserId.toString(),
        "REJECTION",
        entryName,
        reason);
  }

  /** Approval → notify submitter ("je recept is live"). */
  @Override
  public void notifyApproval(UUID submitterUserId, String entryName) {
    send(
        submitterUserId == null ? "SUBMITTER_PLACEHOLDER" : submitterUserId.toString(),
        "APPROVAL",
        entryName,
        null);
  }

  private void send(String to, String type, String entryName, String reason) {
    try {
      notificationWebClient
          .post()
          .uri("/internal/emails/submission")
          .header("X-Internal-Secret", internalSecret)
          .bodyValue(
              Map.of(
                  "to",
                  to,
                  "type",
                  type,
                  "entryName",
                  entryName == null ? "" : entryName,
                  "reason",
                  reason == null ? "" : reason))
          .retrieve()
          .toBodilessEntity()
          .block(Duration.ofSeconds(10));
    } catch (Exception e) {
      // Best-effort (V12): loggen en doorgaan — de admin-flow gaat door.
      log.warn("Submission-mail MISLUKT ({} / {}): {}", type, entryName, e.getMessage());
    }
  }
}
