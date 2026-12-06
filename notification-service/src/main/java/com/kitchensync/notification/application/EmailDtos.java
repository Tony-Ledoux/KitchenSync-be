package com.kitchensync.notification.application;

import java.time.LocalDate;
import java.util.List;

/**
 * DTO's van de interne mail-API (spec §3.7/§4.7). Records; immutable. De payloads komen van de
 * aanroepende services (auth: invite; inventory: expiring-digest; recipe/inventory: submission/
 * reject) — notification-service "kent" de domeinen niet zelf (stateless, geen DB).
 */
public final class EmailDtos {

  private EmailDtos() {}

  /** POST /internal/emails/expiring: HTML-digest van items die binnen N dagen verlopen. */
  public record ExpiringEmailRequest(String to, List<ExpiringItem> items) {}

  /** Én vervallend item in de digest. */
  public record ExpiringItem(String name, String quantity, String unit, LocalDate expiryDate) {}

  /**
   * POST /internal/emails/invite: uitnodigingslink + QR (default V11). De QR-payload is de
   * accept-URL ({@code INVITE_BASE_URL}/invites/accept?token=…); de token zelf zit in de link.
   */
  public record InviteEmailRequest(String to, String householdName, String inviteToken) {}

  /**
   * POST /internal/emails/submission: nieuwe/PENDING catalogus-entry → notify ADMIN; bij afkeuring
   * → notify submitter met reden. {@code type} onderscheidt beide richtingen.
   */
  public record SubmissionEmailRequest(
      String to, SubmissionType type, String entryName, String reason) {}

  /** Afkeuring vs. nieuwe submit (spec §3.7 SubmissionEmail). */
  public enum SubmissionType {
    NEW_SUBMISSION,
    REJECTION
  }
}
