package com.kitchensync.auth.adapter.out.clients;

import com.kitchensync.auth.application.InviteMailer;
import com.kitchensync.auth.domain.Invite;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Invite-mail via notification-service (fase 5, V12: clients wired in de aanroepende service; POST
 * /internal/emails/invite met X-Internal-Secret). Best-effort: een mail-fout wordt gelogd en
 * blokkeert de invite-flow NIET (de invite zelf is al opgeslagen; de gebruiker kan de link
 * handmatigdelen).
 *
 * <p>Actief alleen met {@code auth.clients.notification.enabled=true} (compose zet dat; de
 * test-context keeps dit uit — geen outbound calls in tests). Zonder deze bean valt de app terug op
 * {@link LoggingInviteMailer} (dev-stub).
 */
@Component
@ConditionalOnProperty(name = "auth.clients.notification.enabled", havingValue = "true")
public class NotificationInviteMailer implements InviteMailer {

  private static final Logger log = LoggerFactory.getLogger(NotificationInviteMailer.class);

  private final WebClient notificationWebClient;
  private final String internalSecret;

  public NotificationInviteMailer(
      WebClient notificationWebClient,
      @Value("${auth.clients.notification.internal-secret:}") String internalSecret) {
    this.notificationWebClient = notificationWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  public void send(Invite invite) {
    try {
      notificationWebClient
          .post()
          .uri("/internal/emails/invite")
          .header("X-Internal-Secret", internalSecret)
          .bodyValue(
              Map.of(
                  "to", invite.email(),
                  "householdName", invite.householdId().toString(),
                  "inviteToken", invite.token()))
          .retrieve()
          .toBodilessEntity()
          .block(Duration.ofSeconds(10));
      log.info("Invite-mail verstuurd naar {} (notification-service)", invite.email());
    } catch (Exception e) {
      // Best-effort (V12): loggen en doorgaan — de invite zelf is al opgeslagen.
      log.warn(
          "Invite-mail MISLUKT naar {} (notification-service): {} — invite blijft geldig",
          invite.email(),
          e.getMessage());
    }
  }
}
