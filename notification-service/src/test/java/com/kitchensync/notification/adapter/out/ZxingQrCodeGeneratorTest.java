package com.kitchensync.notification.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * ZXing-QR-generator (default V11): de output is een geldig PNG-voorbeeld dat terug te lezen is —
 * bewijs dat de BitMatrix→BufferedImage→PNG-pijp werkt (de QR-inhoud zelf is in de use-case-test
 * gedekt via de payload-assert).
 */
class ZxingQrCodeGeneratorTest {

  private final ZxingQrCodeGenerator generator = new ZxingQrCodeGenerator();

  @Test
  void producesReadablePng() throws Exception {
    byte[] png = generator.pngFor("http://localhost:8084/invites/accept?token=abc");

    // PNG-magic (89 50 4E 47).
    assertThat(png.length).isGreaterThan(100);
    assertThat(png[0] & 0xFF).isEqualTo(0x89);
    assertThat(png[1]).isEqualTo((byte) 'P');
    assertThat(png[2]).isEqualTo((byte) 'N');
    assertThat(png[3]).isEqualTo((byte) 'G');

    // Terug te lezen als afbeelding met de verwachte afmeting.
    var image = ImageIO.read(new ByteArrayInputStream(png));
    assertThat(image).isNotNull();
    assertThat(image.getWidth()).isEqualTo(256);
    assertThat(image.getHeight()).isEqualTo(256);
  }

  @Test
  void differentPayloadsProduceDifferentImages() {
    byte[] a = generator.pngFor("http://localhost:8084/invites/accept?token=a");
    byte[] b = generator.pngFor("http://localhost:8084/invites/accept?token=b");
    assertThat(a).isNotEqualTo(b);
  }
}
