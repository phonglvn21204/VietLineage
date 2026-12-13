package com.company.project.module.restoration;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.support.RestorationImages;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestorationImageBoundaryTest {
    private byte[] jpeg() throws Exception {
        var image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        int[] colors = {0xff0000, 0x00ff00, 0x0000ff, 0xffffff, 0x000000, 0xffff00};
        for (int i = 0; i < colors.length; i++) {
            image.setRGB(i % 3, i / 3, colors[i]);
        }
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }

    private byte[] exif(byte[] jpeg, byte[] tiff) throws Exception {
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(new byte[]{-1, -31, 0, (byte) (tiff.length + 8), 'E', 'x', 'i', 'f', 0, 0});
        out.write(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private byte[] tiff(int orientation, ByteOrder order) {
        ByteBuffer tiff = ByteBuffer.allocate(26).order(order);
        tiff.putShort(order == ByteOrder.LITTLE_ENDIAN ? (short) 0x4949 : (short) 0x4d4d)
                .putShort((short) 42).putInt(8).putShort((short) 1)
                .putShort((short) 274).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0).putInt(0);
        return tiff.array();
    }

    @ParameterizedTest
    @CsvSource({"1,0 1 2 3 4 5", "2,2 1 0 5 4 3", "3,5 4 3 2 1 0", "4,3 4 5 0 1 2",
            "5,0 3 1 4 2 5", "6,3 0 4 1 5 2", "7,5 2 4 1 3 0", "8,2 5 1 4 0 3"})
    void exifTransformsPreserveTheActualDecodedPixelPlacement(int orientation, String ordering) throws Exception {
        byte[] encoded = jpeg();
        var original = ImageIO.read(new ByteArrayInputStream(encoded));
        int[] pixels = original.getRGB(0, 0, 3, 2, null, 0, 3);
        for (ByteOrder order : new ByteOrder[]{ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
            byte[] normalized = RestorationImages.normalize(exif(encoded, tiff(orientation, order)), "image/jpeg", 100000);
            var actual = ImageIO.read(new ByteArrayInputStream(normalized));
            int width = orientation < 5 ? 3 : 2;
            assertThat(actual.getWidth()).isEqualTo(width);
            assertThat(actual.getHeight()).isEqualTo(orientation < 5 ? 2 : 3);
            String[] expected = ordering.split(" ");
            for (int i = 0; i < expected.length; i++) {
                assertThat(actual.getRGB(i % width, i / width)).as("orientation %s pixel %s", orientation, i)
                        .isEqualTo(pixels[Integer.parseInt(expected[i])]);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BYTE_ORDER", "MAGIC", "IFD_OFFSET", "ENTRY_COUNT", "VALUE_TYPE", "VALUE_COUNT", "ORIENTATION_ZERO", "ORIENTATION_NINE"})
    void invalidExifStructureIsRejectedWithoutGuessingAnOrientation(String scenario) throws Exception {
        ByteBuffer payload = ByteBuffer.wrap(tiff(6, ByteOrder.LITTLE_ENDIAN)).order(ByteOrder.LITTLE_ENDIAN);
        switch (scenario) {
            case "BYTE_ORDER" -> payload.putShort(0, (short) 0x1234);
            case "MAGIC" -> payload.putShort(2, (short) 41);
            case "IFD_OFFSET" -> payload.putInt(4, Integer.MAX_VALUE);
            case "ENTRY_COUNT" -> payload.putShort(8, (short) 10);
            case "VALUE_TYPE" -> payload.putShort(12, (short) 4);
            case "VALUE_COUNT" -> payload.putInt(14, 2);
            case "ORIENTATION_ZERO" -> payload.putShort(18, (short) 0);
            case "ORIENTATION_NINE" -> payload.putShort(18, (short) 9);
            default -> throw new IllegalArgumentException(scenario);
        }
        if (scenario.equals("ENTRY_COUNT")) {
            payload.putShort(10, (short) 100);
        }
        byte[] bytes = exif(jpeg(), payload.array());
        assertThatThrownBy(() -> RestorationImages.normalize(bytes, "image/jpeg", 100000)).isInstanceOf(RestorationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "image/webp", "", "application/pdf"})
    void actualJpegCannotBeRelabeledAsAnotherUploadFormat(String declaredMime) throws Exception {
        byte[] source = jpeg();
        assertThatThrownBy(() -> RestorationImages.normalize(source, declaredMime, source.length)).isInstanceOf(RestorationException.class);
    }

    @Test
    void nullEmptyAndTruncatedInputsHaveNoNormalizedOutput() {
        assertThatThrownBy(() -> RestorationImages.normalizeProviderOutput(null, 100)).isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> RestorationImages.normalize(new byte[]{-1, -40, -1}, "image/jpeg", 100))
                .isInstanceOf(RestorationException.class);
    }

    @Test
    void animatedPngIsRejectedEvenWhenItsFirstFrameIsAValidStillImage() throws Exception {
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        var encoded = new ByteArrayOutputStream();
        ImageIO.write(image, "png", encoded);
        byte[] original = encoded.toByteArray();
        byte[] animationControl = new byte[]{'a', 'c', 'T', 'L', 0, 0, 0, 2, 0, 0, 0, 0};
        var chunk = new ByteArrayOutputStream();
        chunk.write(ByteBuffer.allocate(4).putInt(8).array());
        chunk.write(animationControl);
        CRC32 crc = new CRC32();
        crc.update(animationControl);
        chunk.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
        var animated = new ByteArrayOutputStream();
        animated.write(original, 0, 33);
        animated.write(chunk.toByteArray());
        animated.write(original, 33, original.length - 33);
        assertThatThrownBy(() -> RestorationImages.normalize(animated.toByteArray(), "image/png", 100000))
                .isInstanceOf(RestorationException.class);
    }

    @Test
    void invalidPngChunkBoundsCannotBeTreatedAsAStillImage() throws Exception {
        var encoded = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", encoded);
        byte[] original = encoded.toByteArray();
        for (int length : new int[]{-1, Integer.MAX_VALUE}) {
            byte[] altered = original.clone();
            ByteBuffer.wrap(altered).putInt(33, length);
            assertThatThrownBy(() -> RestorationImages.normalize(altered, "image/png", 100000))
                    .isInstanceOf(RestorationException.class);
        }
    }

    @Test
    void unrelatedJpegAppSegmentsAreNotMistakenForExifOrientation() throws Exception {
        byte[] source = jpeg();
        for (int byteIndex : new int[]{6, 7, 8, 9, 10, 11}) {
            byte[] unrelated = exif(source, tiff(6, ByteOrder.LITTLE_ENDIAN));
            unrelated[byteIndex] = 'X';
            byte[] normalized = RestorationImages.normalize(unrelated, "image/jpeg", 100000);
            var decoded = ImageIO.read(new ByteArrayInputStream(normalized));
            assertThat(decoded.getWidth()).as("mutated EXIF header byte %s", byteIndex).isEqualTo(3);
            assertThat(decoded.getHeight()).isEqualTo(2);
        }
    }

    @Test
    void pngChunksResemblingAnimationControlRemainStillImages() throws Exception {
        var encoded = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", encoded);
        byte[] original = encoded.toByteArray();
        for (int changed = 0; changed < 4; changed++) {
            byte[] chunkData = new byte[]{'a', 'c', 'T', 'L', 0, 0, 0, 2, 0, 0, 0, 0};
            chunkData[changed] = changed < 2 ? (byte) 'z' : (byte) 'Z';
            var chunk = new ByteArrayOutputStream();
            chunk.write(ByteBuffer.allocate(4).putInt(8).array());
            chunk.write(chunkData);
            CRC32 crc = new CRC32();
            crc.update(chunkData);
            chunk.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
            var withChunk = new ByteArrayOutputStream();
            withChunk.write(original, 0, 33);
            withChunk.write(chunk.toByteArray());
            withChunk.write(original, 33, original.length - 33);
            assertThat(RestorationImages.normalize(withChunk.toByteArray(), "image/png", 100000))
                    .as("non-animation chunk %s", changed).isNotEmpty();
        }
    }
}
