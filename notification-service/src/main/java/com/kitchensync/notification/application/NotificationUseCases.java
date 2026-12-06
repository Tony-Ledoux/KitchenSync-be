package com.kitchensync.notification.application;

import com.kitchensync.notification.application.EmailDtos.ExpiringEmailRequest;
import com.kitchensync.notification.application.EmailDtos.ExpiringItem;
import com.kitchensync.notification.application.EmailDtos.InviteEmailRequest;
import com.kitchensync.notification.application.EmailDtos.SubmissionEmailRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Mail-use-cases (spec §3.7, fase 5): expiring-digest, invite met QR (default V11: QR-payload =
 * {@code INVITE_BASE_URL}/invites/accept?token=…) en submission-mails (nieuw → ADMIN; afkeuring →
 * submitter met reden). Stateless — geen DB; de payloads komen van de aanroepende services.
 *
 * <p>Mail-fouten worden als {@link MailSender.MailSendException} doorgegeven; de controller mapt ze
 * naar 502 (best-effort, V12: de hoofdflow van de aanroeper blokkeert niet — die client logt en
 * gaat door).
 */
@Service
public class NotificationUseCases {

  private final MailSender mailSender;
  private final QrCodeGenerator qrCodeGenerator;
  private final String inviteBaseUrl;
  private final String from;

  public NotificationUseCases(
      MailSender mailSender,
      QrCodeGenerator qrCodeGenerator,
      @Value("${notification.invite-base-url:http://localhost:8084}") String inviteBaseUrl,
      @Value("${notification.mail.from:kitchensync@kitchensync.local}") String from) {
    this.mailSender = mailSender;
    this.qrCodeGenerator = qrCodeGenerator;
    this.inviteBaseUrl = inviteBaseUrl;
    this.from = from;
  }

  public String from() {
    return from;
  }

  /**
   * Expiring-digest: HTML-tabel van items die binnen N dagen verlopen (inventory-roeper beslist N).
   */
  public void sendExpiring(ExpiringEmailRequest request) {
    if (request == null || request.to() == null || request.to().isBlank()) {
      throw new IllegalArgumentException("Een expiring-mail vereist een ontvanger");
    }
    StringBuilder rows = new StringBuilder();
    for (ExpiringItem item :
        request.items() == null ? java.util.List.<ExpiringItem>of() : request.items()) {
      rows.append("<tr><td>")
          .append(escape(item.name()))
          .append("</td><td>")
          .append(item.quantity() == null ? "" : escape(item.quantity()))
          .append(" ")
          .append(item.unit() == null ? "" : escape(item.unit()))
          .append("</td><td>")
          .append(item.expiryDate() == null ? "" : item.expiryDate())
          .append("</td></tr>");
    }
    // Het template is bewust simpel (school-project; geen Thymeleaf-nodeig).
    String html =
        """
        <html><body>
        <h2>Deze items verlopen binnenkort</h2>
        <p>Bekijk je voorraad en kies wat je op wilt:</p>
        <table border="1" cellpadding="6" cellspacing="0">
        <tr><th>Product</th><th>Hoeveelheid</th><th>Verloopt op</th></tr>
        %s
        </table>
        </body></html>
        """
            .formatted(rows);
    mailSender.send(request.to(), "KitchenSync: items verlopen binnenkort", html, null, null);
  }

  /** Invite: accept-link + QR (payload = accept-URL, default V11). */
  public void sendInvite(InviteEmailRequest request) {
    if (request == null || request.to() == null || request.to().isBlank()) {
      throw new IllegalArgumentException("Een invite-mail vereist een ontvanger");
    }
    if (request.inviteToken() == null || request.inviteToken().isBlank()) {
      throw new IllegalArgumentException("Een invite-mail vereist een token");
    }
    String acceptUrl = inviteBaseUrl + "/invites/accept?token=" + request.inviteToken();
    byte[] qr = qrCodeGenerator.pngFor(acceptUrl);
    String household =
        request.householdName() == null ? "onze keuken" : escape(request.householdName());
    String html =
        """
        <html><body>
        <h2>Uitnodiging voor %s</h2>
        <p>Een huishouden van KitchenSync heeft je uitgenodigd. Accepteer via de link hieronder
        of scan de QR-code (bijgevoegd):</p>
        <p><a href="%s">%s</a></p>
        <p>Deze link is eenmalig geldig.</p>
        </body></html>
        """
            .formatted(household, acceptUrl, acceptUrl);
    mailSender.send(
        request.to(), "KitchenSync: uitnodiging voor " + household, html, qr, "invite-qr.png");
  }

  /** Submission-mail: nieuw → ADMIN ("bekijk in admin"); afkeuring → submitter met reden. */
  public void sendSubmission(SubmissionEmailRequest request) {
    if (request == null || request.to() == null || request.to().isBlank()) {
      throw new IllegalArgumentException("Een submission-mail vereist een ontvanger");
    }
    if (request.type() == null) {
      throw new IllegalArgumentException("Een submission-mail vereist een type");
    }
    String entry =
        request.entryName() == null ? "een catalogus-entry" : escape(request.entryName());
    String html;
    String subject;
    if (request.type() == EmailDtos.SubmissionType.NEW_SUBMISSION) {
      subject = "KitchenSync: nieuwe submit — " + entry;
      html =
          """
          <html><body>
          <h2>Nieuwe submit wacht op goedkeuring</h2>
          <p>"%s" is ingediend en wacht op review.</p>
          <p>Bekijk in admin: /admin/submissions</p>
          </body></html>
          """
              .formatted(entry);
    } else {
      subject = "KitchenSync: je submit is afgekeurd — " + entry;
      html =
          """
          <html><body>
          <h2>Afgekeurd: %s</h2>
          <p>Reden: %s</p>
          <p>Je kunt het aanpassen en opnieuw indienen.</p>
          </body></html>
          """
              .formatted(
                  entry,
                  request.reason() == null ? "(geen reden opgegeven)" : escape(request.reason()));
    }
    mailSender.send(request.to(), subject, html, null, null);
  }

  private static String escape(String value) {
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }
}
