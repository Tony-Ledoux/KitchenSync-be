package com.kitchensync.auth.domain;

/** Levenscyclus van een uitnodiging (spec §3.2). */
public enum InviteStatus {
  PENDING,
  ACCEPTED,
  REVOKED
}
