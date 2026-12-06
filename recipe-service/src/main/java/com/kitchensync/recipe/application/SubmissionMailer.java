package com.kitchensync.recipe.application;

import java.util.UUID;

/**
 * Port voor submission-notificaties (fase 5, V12: notification-service in adapter.out.clients;
 * optioneel — admin-use-cases injecten een ObjectProvider, dus zonder client gaat de flow door).
 * Best-effort: implementaties loggen een mail-fout en werpen nooit.
 */
public interface SubmissionMailer {

  /** Nieuwe PENDING submit → notify ADMIN ("bekijk in admin"). */
  void notifyNewSubmission(String entryName);

  /** Afkeuring → notify submitter met reden. */
  void notifyRejection(UUID submitterUserId, String entryName, String reason);

  /** Approval → notify submitter ("je recept is live"). */
  void notifyApproval(UUID submitterUserId, String entryName);
}
