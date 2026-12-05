package com.kitchensync.auth.adapter.out.clients;

import com.kitchensync.auth.application.InviteMailer;
import com.kitchensync.auth.domain.Invite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Dev-stub: logt de invite-link (QR-payload = accept-URL) i.p.v. mail te sturen. Fase 5 vervangt
 * dit door de notification-service-client (POST /internal/emails/invite).
 */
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
