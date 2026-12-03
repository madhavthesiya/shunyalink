package com.shunyalink.url;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** The logo covers the middle of every QR code, so each code is read back the way a phone reads it. */
class QrControllerTest {

    @ParameterizedTest
    @ValueSource(ints = {100, 150, 300, 1000}) // 100 and 1000 are the limits the endpoint allows; the site asks for 300
    void aQrCode_withTheLogoOnIt_stillScansToTheShortLink(int size) throws Exception {
        QrController controller = new QrController(new DefaultResourceLoader());
        ReflectionTestUtils.setField(controller, "baseUrl", "https://sl.madhavv.me");

        BufferedImage qr = ImageIO.read(new ByteArrayInputStream(controller.generateQr("Kx9Qa2m", size).getBody()));

        assertThat(new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(qr)))).getText())
                .isEqualTo("https://sl.madhavv.me/Kx9Qa2m");
    }
}
