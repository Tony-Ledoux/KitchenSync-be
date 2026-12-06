package com.kitchensync.auth.adapter.out.clients;

import com.kitchensync.auth.application.InviteMailer;
import com.kitchensync.auth.domain.Invite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Dev-stub: logt de invite-link (QR-payload = accept-URL) i.p.v. mail te sturen. Actief wanneer de
 * notification-client UIT staat (tests / dev-zonder-notification-service); compose zet {@code
 * auth.clients.notification.enabled=true} → dan wint {@link NotificationInviteMailer} (V12:
 * best-effort mail via notification-service).
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "auth.clients.notification.enabled",
    havingValue = "false",
    matchIfMissing = true)
@Component
public class LoggingInviteMailer implements InviteMailer {

  private static final Logger log = LoggerFactory.getLogger(LoggingInviteMailer.class);

  @Override
  public void send(Invite invite) {
    log.info(
        "Invite voor {} (huishouden {}, TTL 7d) — accept-URL:"
            + " http://localhost:8084/invites/accept?token={}",
        invite.email(),
        invite.householdId(),
        invite.token());
  }
}
