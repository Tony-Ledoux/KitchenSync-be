package com.kitchensync.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kitchensync.notification.application.EmailDtos.ExpiringEmailRequest;
import com.kitchensync.notification.application.EmailDtos.ExpiringItem;
import com.kitchensync.notification.application.EmailDtos.InviteEmailRequest;
import com.kitchensync.notification.application.EmailDtos.SubmissionEmailRequest;
import com.kitchensync.notification.application.EmailDtos.SubmissionType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pure use-case-tests (mail + QR zijn stubs): de HTML-templates, de QR-payload (accept-URL, default
 * V11) en de validatie-grenzen.
 */
class NotificationUseCasesTest {

  /** Vangt verzonden mails op (test-stub). */
  private static final class RecordingMailSender implements MailSender {
    final List<Mail> sent = new ArrayList<>();

    @Override
    public void send(
        String to, String subject, String htmlBody, byte[] attachmentPng, String attachmentName) {
      sent.add(new Mail(to, subject, htmlBody, attachmentPng, attachmentName));
    }
  }

  private record Mail(String to, String subject, String html, byte[] png, String pngName) {}

  /** Vangt QR-payloads op (test-stub). */
  private static final class RecordingQr implements QrCodeGenerator {
    final List<String> payloads = new ArrayList<>();

    @Override
    public byte[] pngFor(String payload) {
      payloads.add(payload);
      return new byte[] {1, 2, 3}; // dummy-PNG
    }
  }

  private final RecordingMailSender mail = new RecordingMailSender();
  private final RecordingQr qr = new RecordingQr();
  private final NotificationUseCases useCases =
      new NotificationUseCases(mail, qr, "http://localhost:8084", "kitchensync@test.local");

  @Test
  void expiringRendersItemRows() {
    useCases.sendExpiring(
        new ExpiringEmailRequest(
            "houde@thuis.nl",
            List.of(new ExpiringItem("Melk", "1", "liter", LocalDate.of(2026, 12, 8)))));

    assertThat(mail.sent).hasSize(1);
    Mail sent = mail.sent.getFirst();
    assertThat(sent.to()).isEqualTo("houde@thuis.nl");
    assertThat(sent.html()).contains("Melk").contains("2026-12-08");
    assertThat(sent.png()).isNull();
  }

  @Test
  void expiringWithoutItemsStillSends() {
    useCases.sendExpiring(new ExpiringEmailRequest("houde@thuis.nl", List.of()));
    assertThat(mail.sent).hasSize(1);
  }

  @Test
  void expiringWithoutRecipientIs400() {
    assertThatThrownBy(() -> useCases.sendExpiring(new ExpiringEmailRequest("", List.of())))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void inviteGeneratesQrForAcceptUrl() {
    useCases.sendInvite(new InviteEmailRequest("vriend@thuis.nl", "Keuken van Jan", "token-123"));

    assertThat(qr.payloads).containsExactly("http://localhost:8084/invites/accept?token=token-123");
    Mail sent = mail.sent.getFirst();
    assertThat(sent.html()).contains("http://localhost:8084/invites/accept?token=token-123");
    assertThat(sent.png()).isEqualTo(new byte[] {1, 2, 3});
    assertThat(sent.pngName()).isEqualTo("invite-qr.png");
  }

  @Test
  void inviteWithoutTokenIs400() {
    assertThatThrownBy(() -> useCases.sendInvite(new InviteEmailRequest("a@b.nl", null, " ")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void newSubmissionNotifiesAdmin() {
    useCases.sendSubmission(
        new SubmissionEmailRequest(
            "admin@thuis.nl", SubmissionType.NEW_SUBMISSION, "Wortelpasta", null));

    Mail sent = mail.sent.getFirst();
    assertThat(sent.subject()).contains("nieuwe submit");
    assertThat(sent.html()).contains("Wortelpasta").contains("/admin/submissions");
  }

  @Test
  void rejectionNotifiesSubmitterWithReason() {
    useCases.sendSubmission(
        new SubmissionEmailRequest(
            "submitter@thuis.nl",
            SubmissionType.REJECTION,
            "Wortelpasta",
            "te weinig ingredienten"));

    Mail sent = mail.sent.getFirst();
    assertThat(sent.subject()).contains("afgekeurd");
    assertThat(sent.html()).contains("te weinig ingredienten");
  }

  @Test
  void submissionWithoutTypeIs400() {
    assertThatThrownBy(
            () -> useCases.sendSubmission(new SubmissionEmailRequest("a@b.nl", null, "X", null)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
