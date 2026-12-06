package com.kitchensync.notification.adapter.out;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.kitchensync.notification.application.QrCodeGenerator;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * ZXing-implementatie van {@link QrCodeGenerator} (default V11: Apache-2.0, puur Java). De
 * QR-payload is de invite accept-URL; PNG-codering gebeurt via JDK ImageIO (de javase-module met
 * MatrixToImageWriter is een extra dependency die hier niet nodig is).
 */
@Component
public class ZxingQrCodeGenerator implements QrCodeGenerator {

  private static final int SIZE = 256;

  @Override
  public byte[] pngFor(String payload) {
    try {
      QRCodeWriter writer = new QRCodeWriter();
      BitMatrix matrix =
          writer.encode(
              payload,
              BarcodeFormat.QR_CODE,
              SIZE,
              SIZE,
              Map.of(EncodeHintType.CHARACTER_SET, "UTF-8"));
      BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
      for (int x = 0; x < SIZE; x++) {
        for (int y = 0; y < SIZE; y++) {
          image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xFFFFFF);
        }
      }
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (Exception e) {
      throw new IllegalStateException("QR-generatie mislukt", e);
    }
  }
}
