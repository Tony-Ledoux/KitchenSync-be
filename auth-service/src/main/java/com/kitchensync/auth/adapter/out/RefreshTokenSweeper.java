package com.kitchensync.auth.adapter.out;

import com.kitchensync.auth.application.RefreshTokens;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodieke opschoning van verlopen refresh-tokens (spec §4.1.1: lazy bij refresh + sweep; geen
 * aparte scheduler-service nodig — in-process {@code @Scheduled} volstaat).
 */
@Component
public class RefreshTokenSweeper {

  private static final Logger log = LoggerFactory.getLogger(RefreshTokenSweeper.class);

  private final RefreshTokens refreshTokens;

  public RefreshTokenSweeper(RefreshTokens refreshTokens) {
    this.refreshTokens = refreshTokens;
  }

  /** Elk uur: verwijder tokens die verlopen zijn (expires_at < nu). */
  @Scheduled(fixedDelay = 3_600_000L, initialDelay = 60_000L)
  public void sweep() {
    int removed = refreshTokens.sweep(Instant.now());
    if (removed > 0) {
      log.info("Refresh-token-sweep: {} verlopen tokens verwijderd", removed);
    }
  }
}
