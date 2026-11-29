package com.chithira.fierydesk.document;

import java.awt.geom.AffineTransform;
import java.awt.image.AffineTransformOp;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The EXIF "Orientation" flag of a JPEG (phones store the pixels as the sensor saw them and add this flag instead of
 * turning the picture). 1 = upright; 3 = turn 180°; 6 = turn 90° clockwise; 8 = turn 90° counter-clockwise;
 * 2/4/5/7 = the same with a mirror. Read straight from the JPEG bytes, no library needed.
 */
public final class ImageOrientation {

    public static final int UPRIGHT = 1;

    /** EXIF sits near the start of the file; this much is enough to find it. */
    private static final int HEADER_BYTES = 256 * 1024;

    private ImageOrientation() {}

    /** The orientation flag of an image file, or {@link #UPRIGHT} when there is none (or it isn't a JPEG). */
    public static int of(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return of(in.readNBytes(HEADER_BYTES));
        } catch (IOException e) {
            return UPRIGHT;
        }
    }

    /** The orientation flag found in the first bytes of a JPEG, or {@link #UPRIGHT}. */
    public static int of(byte[] bytes) {
        try {
            if (bytes.length < 4 || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8) return UPRIGHT;
            int position = 2;
            while (position + 4 <= bytes.length && (bytes[position] & 0xFF) == 0xFF) {
                int marker = bytes[position + 1] & 0xFF;
                if (marker == 0xDA || marker == 0xD9) break;                  // image data starts: no EXIF
                int length = ((bytes[position + 2] & 0xFF) << 8) | (bytes[position + 3] & 0xFF);
                int segment = position + 4;
                if (marker == 0xE1 && segment + 6 <= bytes.length && startsWithExif(bytes, segment)) {
                    return orientationInTiff(bytes, segment + 6, Math.min(bytes.length, position + 2 + length));
                }
                position += 2 + length;
            }
        } catch (RuntimeException malformed) {
            // a broken EXIF block: treat the image as upright
        }
        return UPRIGHT;
    }

    /** True when the picture must be turned a quarter turn, so its width and height swap. */
    public static boolean swapsSides(int orientation) {
        return orientation >= 5 && orientation <= 8;
    }

    /** The image turned (and mirrored) upright, or the same image when it already is. */
    public static BufferedImage apply(BufferedImage image, int orientation) {
        if (orientation <= UPRIGHT || orientation > 8) return image;
        int w = image.getWidth(), h = image.getHeight();
        // where a stored pixel (x, y) belongs in the upright picture: x' = m00·x + m01·y + m02, y' = m10·x + m11·y + m12
        AffineTransform t = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);     // mirrored left↔right
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);    // turned 180°
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);     // mirrored top↔bottom
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);      // transposed
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);     // turn 90° clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);    // transverse
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);     // turn 90° counter-clockwise
            default -> null;
        };
        if (t == null) return image;
        boolean swap = swapsSides(orientation);
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h,
                image.getType() == BufferedImage.TYPE_CUSTOM ? BufferedImage.TYPE_INT_RGB : image.getType());
        // quarter turns and mirrors map pixels exactly: no interpolation, so no softening of the print
        return new AffineTransformOp(t, AffineTransformOp.TYPE_NEAREST_NEIGHBOR).filter(image, out);
    }

    private static boolean startsWithExif(byte[] b, int at) {
        return b[at] == 'E' && b[at + 1] == 'x' && b[at + 2] == 'i' && b[at + 3] == 'f' && b[at + 4] == 0 && b[at + 5] == 0;
    }

    /** Reads tag 0x0112 from the first IFD of the TIFF block inside the EXIF segment. */
    private static int orientationInTiff(byte[] b, int tiff, int end) {
        boolean littleEndian = b[tiff] == 'I' && b[tiff + 1] == 'I';
        int ifd = tiff + readInt(b, tiff + 4, littleEndian);
        if (ifd + 2 > end) return UPRIGHT;
        int entries = readShort(b, ifd, littleEndian);
        for (int i = 0; i < entries; i++) {
            int entry = ifd + 2 + i * 12;
            if (entry + 12 > end) break;
            if (readShort(b, entry, littleEndian) == 0x0112) {
                int value = readShort(b, entry + 8, littleEndian);
                return value >= 1 && value <= 8 ? value : UPRIGHT;
            }
        }
        return UPRIGHT;
    }

    private static int readShort(byte[] b, int at, boolean littleEndian) {
        return littleEndian ? (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 : (b[at] & 0xFF) << 8 | (b[at + 1] & 0xFF);
    }

    private static int readInt(byte[] b, int at, boolean littleEndian) {
        return littleEndian
                ? (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24
                : (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | (b[at + 3] & 0xFF);
    }
}
