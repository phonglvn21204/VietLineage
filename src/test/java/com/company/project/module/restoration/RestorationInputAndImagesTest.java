package com.company.project.module.restoration;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.support.RestorationImages;
import com.company.project.module.restoration.validator.RestorationInput;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestorationInputAndImagesTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"RESTORE\",\"url\":\"https://evil.test\"}",
            "{\"uploadId\":1,\"uploadId\":2,\"uploadVersion\":0,\"mode\":\"RESTORE\"}",
            "{\"uploadId\":\"1\",\"uploadVersion\":0,\"mode\":\"RESTORE\"}",
            "{\"uploadId\":1,\"uploadVersion\":-1,\"mode\":\"RESTORE\"}",
            "{\"uploadId\":1,\"uploadVersion\":0,\"mode\":null}",
            "{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"TEXT\"}",
            "{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"RESTORE\"}{}"})
    void rejectsUntrustedCreateShapes(String body) {
        assertThatThrownBy(() -> RestorationInput.create(body)).isInstanceOf(RestorationException.class);
    }

    @Test
    void rejectsFakeMimeAndOversizedDecodedImage() throws Exception {
        byte[] png = png();
        assertThatThrownBy(() -> RestorationImages.normalize(png, "image/jpeg", 100000))
                .isInstanceOf(RestorationException.class);
        ByteBuffer.wrap(png).putInt(16, 20000).putInt(20, 20000);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 17);
        ByteBuffer.wrap(png).putInt(29, (int) crc.getValue());
        assertThatThrownBy(() -> RestorationImages.normalize(png, "image/png", 100000))
                .isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> RestorationImages.normalizeProviderOutput(png, 100000))
                .isInstanceOf(RestorationException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
    void normalizesJpegOrientationAndRemovesExif(int orientation) throws Exception {
        var jpeg = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "jpeg", jpeg);
        var exif = new ByteArrayOutputStream();
        exif.write(new byte[]{(byte) 255, (byte) 225, 0, 34, 'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 18, 0, 3, 0, 0, 0, 1, 0,
                (byte) orientation, 0, 0, 0, 0, 0, 0});
        byte[] source = jpeg.toByteArray();
        var joined = new ByteArrayOutputStream();
        joined.write(source, 0, 2);
        joined.write(exif.toByteArray());
        joined.write(source, 2, source.length - 2);
        byte[] normalized = RestorationImages.normalize(joined.toByteArray(), "image/jpeg", 100000);
        assertThat(RestorationImages.normalizeProviderOutput(joined.toByteArray(), 100000)).isEqualTo(normalized);
        var image = ImageIO.read(new ByteArrayInputStream(normalized));
        assertThat(image.getWidth()).isEqualTo(orientation >= 5 ? 2 : 3);
        assertThat(image.getHeight()).isEqualTo(orientation >= 5 ? 3 : 2);
        assertThat(normalized[0]).isEqualTo((byte) 137);
        assertThat(RestorationImages.checksum(normalized)).hasSize(64);
    }

    @Test
    void rejectsUnsupportedInputAndPagination() {
        assertThatThrownBy(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":10485761}"))
                .isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> RestorationInput.key("short")).isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> RestorationInput.page(0, 101)).isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> RestorationImages.normalize(new byte[]{1, 2, 3}, "image/png", 100))
                .isInstanceOf(RestorationException.class);
    }

    private byte[] png() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }

    @Test
    void providerDetectionRetainsByteAndFormatLimits() throws Exception {
        byte[] png = png();
        assertThatThrownBy(() -> RestorationImages.normalizeProviderOutput(png, png.length - 1))
                .isInstanceOf(RestorationException.class);
        var gif = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "gif", gif);
        assertThatThrownBy(() -> RestorationImages.normalizeProviderOutput(gif.toByteArray(), 100000))
                .isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> RestorationImages.normalizeProviderOutput(new byte[0], 100000))
                .isInstanceOf(RestorationException.class);
    }
}
