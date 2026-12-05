package com.kitchensync.auth.application;

import com.kitchensync.auth.domain.Invite;

/**
 * Port voor het versturen van invite-mails (accept-link + QR). Fase 5: implementatie roept
 * notification-service aan (POST /internal/emails/invite, X-Internal-Secret). Nu: logging-stub
 * zodat de dev-flow werkend is zonder notification-service.
 */
public interface InviteMailer {

  void send(Invite invite);
}
