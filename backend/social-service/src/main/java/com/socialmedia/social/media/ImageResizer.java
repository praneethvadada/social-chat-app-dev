package com.socialmedia.social.media;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;

/**
 * Shrinks a photo to a given display width with plain Java (no native libraries).
 * Turns the photo upright using its EXIF orientation (phone cameras store most
 * photos sideways plus a "rotate me" tag that ImageIO ignores), drops all
 * metadata (location etc.), and writes JPEG, or PNG when the photo has
 * transparency. Returns null for formats Java can't read (HEIC, WebP, CMYK JPEG)
 * so the caller falls back to the original.
 */
final class ImageResizer {

    record Result(byte[] bytes, String contentType) {}

    private static final long MAX_DECODED_PIXELS = 50_000_000L;

    private ImageResizer() {}

    static Result resize(byte[] input, int targetWidth) throws Exception {
        int orientation = exifOrientation(input);
        boolean sideways = orientation >= 5 && orientation <= 8;

        BufferedImage src;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            if (in == null) return null;
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                int shownWidth = sideways ? h : w;
                // Read only every Nth pixel when the photo is far bigger than needed: much less memory and time.
                int step = Math.max(1, shownWidth / (targetWidth * 2));
                while ((long) (w / step) * (h / step) > MAX_DECODED_PIXELS) step++;
                ImageReadParam p = reader.getDefaultReadParam();
                if (step > 1) p.setSourceSubsampling(step, step, 0, 0);
                src = reader.read(0, p);
            } catch (javax.imageio.IIOException unreadable) {
                return null; // e.g. CMYK JPEG
            } finally {
                reader.dispose();
            }
        }
        if (src == null) return null;

        boolean alpha = src.getColorModel().hasAlpha();
        int sw = sideways ? src.getHeight() : src.getWidth();
        int sh = sideways ? src.getWidth() : src.getHeight();
        int tw = Math.min(targetWidth, sw);
        int th = Math.max(1, (int) Math.round((double) sh * tw / sw));

        BufferedImage img = upright(src, orientation, alpha);
        // Halve in steps first: one big bilinear jump from 4000px to 640px looks grainy.
        while (img.getWidth() / 2 >= tw) {
            img = scale(img, img.getWidth() / 2, Math.max(1, img.getHeight() / 2), alpha);
        }
        if (img.getWidth() != tw) img = scale(img, tw, th, alpha);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (alpha) {
            ImageIO.write(img, "png", out);
            return new Result(out.toByteArray(), "image/png");
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam wp = writer.getDefaultWriteParam();
            wp.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            wp.setCompressionQuality(targetWidth <= 160 ? 0.7f : 0.82f);
            if (wp.canWriteProgressive()) wp.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new IIOImage(img, null, null), wp);
        } finally {
            writer.dispose();
        }
        return new Result(out.toByteArray(), "image/jpeg");
    }

    private static BufferedImage scale(BufferedImage src, int w, int h, boolean alpha) {
        BufferedImage dst = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return dst;
    }

    /** Applies EXIF orientation 1-8 and converts to a plain RGB/ARGB image. */
    private static BufferedImage upright(BufferedImage src, int o, boolean alpha) {
        int w = src.getWidth(), h = src.getHeight();
        boolean swap = o >= 5 && o <= 8;
        AffineTransform t = new AffineTransform();
        switch (o) {
            case 2 -> { t.translate(w, 0); t.scale(-1, 1); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.translate(0, h); t.scale(1, -1); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { }
        }
        BufferedImage dst = new BufferedImage(swap ? h : w, swap ? w : h,
                alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        if (!alpha) {
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, dst.getWidth(), dst.getHeight());
        }
        g.drawImage(src, t, null);
        g.dispose();
        return dst;
    }

    /** EXIF orientation tag (1-8) of a JPEG, or 1 when absent / not a JPEG. */
    static int exifOrientation(byte[] b) {
        try {
            if (b.length < 4 || (b[0] & 0xFF) != 0xFF || (b[1] & 0xFF) != 0xD8) return 1;
            int i = 2;
            while (i + 4 < b.length) {
                if ((b[i] & 0xFF) != 0xFF) return 1;
                int marker = b[i + 1] & 0xFF;
                if (marker == 0xDA || marker == 0xD9) return 1; // image data starts: no EXIF before it
                int len = ((b[i + 2] & 0xFF) << 8) | (b[i + 3] & 0xFF);
                if (marker == 0xE1 && len > 14 && i + 2 + len <= b.length
                        && b[i + 4] == 'E' && b[i + 5] == 'x' && b[i + 6] == 'i' && b[i + 7] == 'f') {
                    int tiff = i + 10;
                    boolean le = b[tiff] == 'I';
                    int ifd = tiff + read32(b, tiff + 4, le);
                    int n = read16(b, ifd, le);
                    for (int k = 0; k < n; k++) {
                        int e = ifd + 2 + k * 12;
                        if (e + 12 > b.length) break;
                        if (read16(b, e, le) == 0x0112) {
                            int v = read16(b, e + 8, le);
                            return v >= 1 && v <= 8 ? v : 1;
                        }
                    }
                    return 1;
                }
                i += 2 + len;
            }
        } catch (RuntimeException ignored) {
            // malformed EXIF: treat as upright
        }
        return 1;
    }

    private static int read16(byte[] b, int i, boolean le) {
        return le ? (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8) : ((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF);
    }

    private static int read32(byte[] b, int i, boolean le) {
        return le ? (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8) | ((b[i + 2] & 0xFF) << 16) | ((b[i + 3] & 0xFF) << 24)
                : ((b[i] & 0xFF) << 24) | ((b[i + 1] & 0xFF) << 16) | ((b[i + 2] & 0xFF) << 8) | (b[i + 3] & 0xFF);
    }
}
