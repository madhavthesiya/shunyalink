package com.shunyalink.url;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.shunyalink.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The logo covers the middle of every QR code, so each code is read back the way a phone reads it. */
class QrControllerTest {

    @ParameterizedTest
    @ValueSource(ints = {100, 150, 300, 1000}) // 100 and 1000 are the limits the endpoint allows; the site asks for 300
    void aQrCode_withTheLogoOnIt_stillScansToTheShortLink(int size) throws Exception {
        QrController controller = new QrController(new DefaultResourceLoader());
        ReflectionTestUtils.setField(controller, "baseUrl", "https://sl.madhavv.me");

        BufferedImage qr = ImageIO.read(new ByteArrayInputStream(controller.generateQr("Kx9Qa2m", size).getBody()));

        assertThat(scan(qr)).isEqualTo("https://sl.madhavv.me/Kx9Qa2m");
    }

    /** A bio page lives on the website, not on the short-link address, so its code carries the website's address. */
    @Test
    void aBioPagesQrCode_scansToThePageOnTheWebsite() throws Exception {
        QrController controller = new QrController(new DefaultResourceLoader());
        ReflectionTestUtils.setField(controller, "baseUrl", "https://sl.madhavv.me");
        ReflectionTestUtils.setField(controller, "frontendUrl", "https://shunyalink.madhavv.me");

        BufferedImage qr = ImageIO.read(new ByteArrayInputStream(controller.generatePageQr("aarav_m", 300).getBody()));

        assertThat(scan(qr)).isEqualTo("https://shunyalink.madhavv.me/@aarav_m");
    }

    /** Only a name an account could have: anything else would put any text an asker likes into a ShunyaLink code. */
    @ParameterizedTest
    @ValueSource(strings = {"ab", "Aarav", "a/b", "evil.example", "a_name_of_thirty_one_characters"})
    void aNameNoAccountCouldHave_getsNoCode(String username) {
        QrController controller = new QrController(new DefaultResourceLoader());
        ReflectionTestUtils.setField(controller, "frontendUrl", "https://shunyalink.madhavv.me");

        assertThatThrownBy(() -> controller.generatePageQr(username, 300)).isInstanceOf(BadRequestException.class);
    }

    private static String scan(BufferedImage qr) throws Exception {
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(qr)))).getText();
    }
}
