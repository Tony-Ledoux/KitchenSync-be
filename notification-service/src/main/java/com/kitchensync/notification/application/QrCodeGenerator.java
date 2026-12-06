package com.kitchensync.notification.application;

/**
 * Port voor QR-generatie (default V11):ZXing-implementatie in adapter.out; de use-case vraagt
 * alleen een PNG-byte-array voor een payload (de invite accept-URL). Stub in tests.
 */
public interface QrCodeGenerator {

  /** Genereer een QR-PNG voor {@code payload} (bijv. de invite accept-URL). */
  byte[] pngFor(String payload);
}
