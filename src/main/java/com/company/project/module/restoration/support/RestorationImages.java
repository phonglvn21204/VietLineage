package com.company.project.module.restoration.support;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.validator.RestorationInput;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

public final class RestorationImages {
    private RestorationImages() {
    }

    public static byte[] normalize(byte[] bytes, String mime, int maxBytes) {
        return normalizeImage(bytes, mime, maxBytes);
    }

    /** Keep provider image bytes intact and return the MIME to use in storage. */
    public static String providerOutputMime(byte[] bytes, int maxBytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > maxBytes) {
            throw RestorationException.invalid();
        }
        if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 'P'
                && bytes[2] == 'N' && bytes[3] == 'G' && bytes[4] == 13
                && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10) {
            return "image/png";
        }
        if (bytes.length >= 4 && bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8
                && bytes[2] == (byte) 0xff) {
            return "image/jpeg";
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I'
                && bytes[2] == 'F' && bytes[3] == 'F' && bytes[8] == 'W'
                && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        throw RestorationException.invalid();
    }

    private static byte[] normalizeImage(byte[] bytes, String mime, int maxBytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > maxBytes) {
            throw RestorationException.invalid();
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw RestorationException.invalid();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                String format = reader.getFormatName();
                if (!("PNG".equalsIgnoreCase(format) && "image/png".equals(mime))
                        && !("JPEG".equalsIgnoreCase(format) && "image/jpeg".equals(mime))) {
                    throw RestorationException.invalid();
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > 20000000) {
                    throw RestorationException.invalid();
                }
                if ("PNG".equalsIgnoreCase(format) && animatedPng(bytes)) {
                    throw RestorationException.invalid();
                }
                BufferedImage decoded = reader.read(0);
                BufferedImage oriented = orient(decoded, "JPEG".equalsIgnoreCase(format) ? orientation(bytes) : 1);
                try (var output = new BoundedOutput()) {
                    if (!ImageIO.write(oriented, "png", output)) {
                        throw RestorationException.invalid();
                    }
                    return output.toByteArray();
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException | IndexOutOfBoundsException ex) {
            throw RestorationException.invalid();
        }
    }

    public static String checksum(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    private static boolean animatedPng(byte[] bytes) {
        int offset = 8;
        while (offset + 12 <= bytes.length) {
            int length = ByteBuffer.wrap(bytes, offset, 4).getInt();
            if (length < 0 || (long) offset + length + 12 > bytes.length) {
                throw RestorationException.invalid();
            }
            if (bytes[offset + 4] == 'a' && bytes[offset + 5] == 'c'
                    && bytes[offset + 6] == 'T' && bytes[offset + 7] == 'L') {
                return true;
            }
            offset += length + 12;
        }
        return false;
    }

    private static int orientation(byte[] bytes) {
        int offset = 2;
        while (offset + 4 <= bytes.length && (bytes[offset] & 255) == 255) {
            int marker = bytes[offset + 1] & 255;
            if (marker == 218 || marker == 217) {
                break;
            }
            int length = ((bytes[offset + 2] & 255) << 8) | (bytes[offset + 3] & 255);
            if (length < 2 || offset + 2L + length > bytes.length) {
                throw RestorationException.invalid();
            }
            if (marker == 225 && length >= 16 && bytes[offset + 4] == 'E' && bytes[offset + 5] == 'x'
                    && bytes[offset + 6] == 'i' && bytes[offset + 7] == 'f'
                    && bytes[offset + 8] == 0 && bytes[offset + 9] == 0) {
                var tiff = ByteBuffer.wrap(bytes, offset + 10, length - 8).slice();
                short order = tiff.getShort(0);
                tiff.order(order == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
                if ((order != 0x4949 && order != 0x4d4d) || tiff.getShort(2) != 42) {
                    throw RestorationException.invalid();
                }
                long ifd = Integer.toUnsignedLong(tiff.getInt(4));
                if (ifd + 2 > tiff.limit()) {
                    throw RestorationException.invalid();
                }
                int count = Short.toUnsignedInt(tiff.getShort((int) ifd));
                for (int i = 0; i < count; i++) {
                    long p = ifd + 2 + i * 12L;
                    if (p + 12 > tiff.limit()) {
                        throw RestorationException.invalid();
                    }
                    if (Short.toUnsignedInt(tiff.getShort((int) p)) == 274) {
                        if (tiff.getShort((int) p + 2) != 3 || tiff.getInt((int) p + 4) != 1) {
                            throw RestorationException.invalid();
                        }
                        int value = Short.toUnsignedInt(tiff.getShort((int) p + 8));
                        if (value < 1 || value > 8) {
                            throw RestorationException.invalid();
                        }
                        return value;
                    }
                }
            }
            offset += length + 2;
        }
        return 1;
    }

    private static BufferedImage orient(BufferedImage source, int orientation) {
        int w = source.getWidth();
        int h = source.getHeight();
        BufferedImage target = new BufferedImage(orientation >= 5 ? h : w, orientation >= 5 ? w : h,
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int dx = switch (orientation) { case 2, 3 -> w - x - 1; case 5, 8 -> y; case 6, 7 -> h - y - 1; default -> x; };
                int dy = switch (orientation) { case 3, 4 -> h - y - 1; case 5, 6 -> x; case 7, 8 -> w - x - 1; default -> y; };
                target.setRGB(dx, dy, source.getRGB(x, y));
            }
        }
        return target;
    }

    private static class BoundedOutput extends ByteArrayOutputStream {
        @Override
        public synchronized void write(byte[] bytes, int offset, int length) {
            if ((long) count + length > RestorationInput.OUTPUT_BYTES) {
                throw RestorationException.invalid();
            }
            super.write(bytes, offset, length);
        }
        @Override
        public synchronized void write(int value) {
            if (count >= RestorationInput.OUTPUT_BYTES) {
                throw RestorationException.invalid();
            }
            super.write(value);
        }
    }
}
