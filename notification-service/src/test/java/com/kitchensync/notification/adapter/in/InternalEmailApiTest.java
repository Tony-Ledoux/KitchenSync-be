package com.kitchensync.notification.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.notification.application.MailSender;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Interne mail-API (spec §4.7, fase 5) tegen de draaiende app: secret-guard (404 zonder/verkeerd,
 * 200 met), validatie (400) en mail-fout → 502 (best-effort, V12). De MailSender is een test-stub
 * (@Primary — geen SMTP in de test; de échte SmtpMailSender bestaat wel in de context).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(InternalEmailApiTest.StubMailConfig.class)
class InternalEmailApiTest {

  static final String SECRET = "test-internal-secret";

  @TestConfiguration
  static class StubMailConfig {
    @Bean
    @Primary
    MailSender stubMailSender() {
      return new MailSender() {
        @Override
        public void send(
            String to,
            String subject,
            String htmlBody,
            byte[] attachmentPng,
            String attachmentName) {
          if (SentMail.failNext) {
            SentMail.failNext = false;
            throw new MailSender.MailSendException("SMTP niet bereikbaar (test)", null);
          }
          SentMail.mails.add(new SentMail(to, subject, htmlBody, attachmentPng, attachmentName));
        }
      };
    }
  }

  /** Vangt verzonden mails op (test-stub; statisch want de config is een static nested class). */
  record SentMail(String to, String subject, String html, byte[] png, String pngName) {
    static final List<SentMail> mails = new ArrayList<>();
    static boolean failNext = false;
  }

  @Autowired private RestTestClient restTestClient;

  // --- Secret-guard (patroon §8.44: 404 = "door de security-laag") ---

  @Test
  void endpointWithoutSecretIs404() {
    restTestClient.post().uri("/internal/emails/expiring").exchange().expectStatus().isNotFound();
  }

  @Test
  void endpointWithWrongSecretIs404() {
    String body =
        restTestClient
            .post()
            .uri("/internal/emails/expiring")
            .header("X-Internal-Secret", "fout-secret")
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"to\":\"a@b.nl\",\"items\":[]}")
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("internal-forbidden");
  }

  @Test
  void unmatchedPathIsProblemJsonNotWhitelabel() {
    // Fase 6 stack-test-bevinding: notification heeft geen security-chain → een unmatched pad
    // (buiten de InternalSecretFilter) viel terug op de whitelabel-errorpage (text/html).
    // NotificationErrorAdvice mapt dit naar problem+json met code not-found.
    String body =
        restTestClient
            .get()
            .uri("/onbekend/pad")
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"not-found\"");
  }

  // --- Happy paths (stub-mail) ---

  @Test
  void expiringSendsMail() {
    SentMail.mails.clear();
    restTestClient
        .post()
        .uri("/internal/emails/expiring")
        .header("X-Internal-Secret", SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
{"to":"houde@thuis.nl","items":[{"name":"Melk","quantity":"1","unit":"liter","expiryDate":"2026-12-08"}]}
""")
        .exchange()
        .expectStatus()
        .isOk();
    assertThat(SentMail.mails).hasSize(1);
    assertThat(SentMail.mails.getFirst().to()).isEqualTo("houde@thuis.nl");
    assertThat(SentMail.mails.getFirst().html()).contains("Melk");
  }

  @Test
  void inviteSendsMailWithQrAttachment() {
    SentMail.mails.clear();
    restTestClient
        .post()
        .uri("/internal/emails/invite")
        .header("X-Internal-Secret", SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"to\":\"vriend@thuis.nl\",\"householdName\":\"Jan\",\"inviteToken\":\"t-1\"}")
        .exchange()
        .expectStatus()
        .isOk();
    assertThat(SentMail.mails).hasSize(1);
    assertThat(SentMail.mails.getFirst().png()).isNotNull();
    assertThat(SentMail.mails.getFirst().pngName()).isEqualTo("invite-qr.png");
  }

  @Test
  void submissionSendsMail() {
    SentMail.mails.clear();
    restTestClient
        .post()
        .uri("/internal/emails/submission")
        .header("X-Internal-Secret", SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            """
            {"to":"admin@thuis.nl","type":"NEW_SUBMISSION","entryName":"Wortelpasta"}
            """)
        .exchange()
        .expectStatus()
        .isOk();
    assertThat(SentMail.mails).hasSize(1);
    assertThat(SentMail.mails.getFirst().subject()).contains("Wortelpasta");
  }

  // --- Validatie (400) ---

  @Test
  void expiringWithoutRecipientIs400() {
    String body =
        restTestClient
            .post()
            .uri("/internal/emails/expiring")
            .header("X-Internal-Secret", SECRET)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"to\":\"\",\"items\":[]}")
            .exchange()
            .expectStatus()
            .isBadRequest()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"bad-request\"");
  }

  @Test
  void submissionWithoutTypeIs400() {
    restTestClient
        .post()
        .uri("/internal/emails/submission")
        .header("X-Internal-Secret", SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"to\":\"a@b.nl\",\"entryName\":\"X\"}")
        .exchange()
        .expectStatus()
        .isBadRequest();
  }

  // --- Mail-fout → 502 (best-effort, V12) ---

  @Test
  void mailFailureIs502() {
    SentMail.mails.clear();
    SentMail.failNext = true;
    String body =
        restTestClient
            .post()
            .uri("/internal/emails/expiring")
            .header("X-Internal-Secret", SECRET)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"to\":\"houde@thuis.nl\",\"items\":[]}")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_GATEWAY)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"mail-send-failed\"");
  }
}
