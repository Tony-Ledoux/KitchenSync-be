package com.kitchensync.notification.adapter.out;

import com.kitchensync.notification.application.MailSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP-implementatie van {@link MailSender} (spec §3.7: stateless, SMTP → Mailpit in dev). Elke
 * fout wordt gewrapt in {@link MailSender.MailSendException} — de controller mapt dit naar 502
 * (best-effort, V12: de aanroeper-blokkeert-niet-patroon).
 */
@Component
public class SmtpMailSender implements MailSender {

  private final JavaMailSender mailSender;
  private final String from;

  public SmtpMailSender(
      JavaMailSender mailSender,
      @Value("${notification.mail.from:kitchensync@kitchensync.local}") String from) {
    this.mailSender = mailSender;
    this.from = from;
  }

  @Override
  public void send(
      String to, String subject, String htmlBody, byte[] attachmentPng, String attachmentName) {
    try {
      jakarta.mail.internet.MimeMessage message = mailSender.createMimeMessage();
      MimeMessageHelper helper =
          attachmentPng == null
              ? new MimeMessageHelper(message, false, "UTF-8")
              : new MimeMessageHelper(message, true, "UTF-8");
      helper.setFrom(from);
      helper.setTo(to);
      helper.setSubject(subject);
      helper.setText(htmlBody, true);
      if (attachmentPng != null && attachmentName != null) {
        helper.addAttachment(
            attachmentName,
            new org.springframework.core.io.ByteArrayResource(attachmentPng),
            "image/png");
      }
      mailSender.send(message);
    } catch (Exception e) {
      throw new MailSendException("Mail verzenden mislukt: " + e.getMessage(), e);
    }
  }
}
