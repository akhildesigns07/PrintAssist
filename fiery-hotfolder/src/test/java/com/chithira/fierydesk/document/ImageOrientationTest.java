package com.chithira.fierydesk.document;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phone photos carry an EXIF "turn me" flag; the app turns them upright before measuring or printing. */
class ImageOrientationTest {

    @TempDir
    Path folder;

    private static final int RED = 0xFFFF0000;

    /** A 4 × 2 image whose top-left pixel is red. */
    private static BufferedImage marked() {
        BufferedImage image = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, RED);
        return image;
    }

    @Test
    void everyOrientationPutsTheTopLeftPixelWhereItBelongs() {
        // orientation → expected size and where the stored top-left pixel ends up
        int[][] expected = {
                {1, 4, 2, 0, 0}, {2, 4, 2, 3, 0}, {3, 4, 2, 3, 1}, {4, 4, 2, 0, 1},
                {5, 2, 4, 0, 0}, {6, 2, 4, 1, 0}, {7, 2, 4, 1, 3}, {8, 2, 4, 0, 3}};
        for (int[] row : expected) {
            BufferedImage upright = ImageOrientation.apply(marked(), row[0]);
            assertEquals(new Dimension(row[1], row[2]), new Dimension(upright.getWidth(), upright.getHeight()), "size, orientation " + row[0]);
            assertEquals(RED, upright.getRGB(row[3], row[4]) | 0xFF000000, "red pixel, orientation " + row[0]);
        }
    }

    @Test
    void readsTheFlagFromJpegBytesAndSwapsTheMeasuredSize() throws Exception {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB), "jpg", plain);
        byte[] jpeg = withOrientation(plain.toByteArray(), 6);
        Path photo = folder.resolve("phone.jpg");
        Files.write(photo, jpeg);

        assertEquals(6, ImageOrientation.of(jpeg));
        assertEquals(new Dimension(300, 400), DocumentNormalizer.imageSize(photo).orElseThrow(), "portrait, as the phone meant");
        assertEquals(ImageOrientation.UPRIGHT, ImageOrientation.of(plain.toByteArray()));
        assertTrue(ImageOrientation.swapsSides(8));
    }

    /** Inserts an EXIF block (big-endian TIFF, one IFD entry: Orientation) right after the JPEG's start marker. */
    static byte[] withOrientation(byte[] jpeg, int orientation) {
        byte[] tiff = {'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0};
        byte[] exifHeader = {'E', 'x', 'i', 'f', 0, 0};
        int length = 2 + exifHeader.length + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);                                            // FF D8
        out.write(0xFF);
        out.write(0xE1);
        out.write(length >> 8);
        out.write(length & 0xFF);
        out.writeBytes(exifHeader);
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }
}
