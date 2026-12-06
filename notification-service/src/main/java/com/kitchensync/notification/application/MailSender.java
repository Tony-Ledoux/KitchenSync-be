package com.kitchensync.notification.application;

/**
 * Port voor mail-verzending (application-laag definieert, adapter.out implementeert — patroon
 * WebClient/InventoryClient; stub in tests). Stateless: de service bezit géén database of outbox —
 * een mail-fout wordt gelogd en geeft een 502 terug (best-effort, gebruikersbeslissing V12: mail
 * blokkeert de hoofdflow niet).
 */
public interface MailSender {

  /**
   * Verstuur één mail. {@code attachmentPng} is optioneel (QR voor invites). Fouten (SMTP niet
   * bereikbaar, etc.) worden als {@link MailSendException} gewrapt.
   */
  void send(
      String to, String subject, String htmlBody, byte[] attachmentPng, String attachmentName);

  /** Mail-verzending mislukt (SMTP-fout) — de caller (interne route) mapt dit naar 502. */
  class MailSendException extends RuntimeException {
    public MailSendException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
