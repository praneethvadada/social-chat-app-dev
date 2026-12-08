package com.socialmedia.social.media;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * "Fast start" for MP4/MOV videos: moves the index box (moov) in front of the
 * video data (mdat). Phones usually write the index at the end of the file,
 * so a player streaming it has to fetch the end of the file before it can
 * show the first frame. With the index first, playback starts after the first
 * few hundred KB. The video itself is not re-encoded or changed; only the
 * boxes are reordered and the chunk offsets inside the index are shifted.
 *
 * Returns null when nothing needs doing or the file looks unusual
 * (then the original is stored as it is).
 */
public final class VideoFastStart {

    private static final Set<String> CONTAINERS = Set.of("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf");

    private VideoFastStart() {}

    private record Box(String type, int start, int size) {}

    public static byte[] apply(byte[] file) {
        try {
            List<Box> top = boxes(file, 0, file.length);
            if (top == null) return null;
            int moovIdx = -1, firstMdat = -1;
            for (int i = 0; i < top.size(); i++) {
                String t = top.get(i).type();
                if (t.equals("moov")) moovIdx = i;
                if (t.equals("mdat") && firstMdat < 0) firstMdat = i;
            }
            if (moovIdx < 0 || firstMdat < 0 || moovIdx < firstMdat) return null; // already fast start
            for (int i = moovIdx + 1; i < top.size(); i++) {
                if (top.get(i).type().equals("mdat")) return null; // video data on both sides of the index
            }
            Box moovBox = top.get(moovIdx);

            byte[] moov = new byte[moovBox.size()];
            System.arraycopy(file, moovBox.start(), moov, 0, moov.length);
            if (containsType(moov, "cmov")) return null; // compressed index: leave alone
            // Everything from the first mdat onwards moves back by the moov size.
            if (!shiftOffsets(moov, 8, moov.length, moov.length)) return null;

            byte[] out = new byte[file.length];
            int pos = 0;
            int insertAt = top.get(firstMdat).start();
            System.arraycopy(file, 0, out, pos, insertAt);
            pos += insertAt;
            System.arraycopy(moov, 0, out, pos, moov.length);
            pos += moov.length;
            for (int i = firstMdat; i < top.size(); i++) {
                if (i == moovIdx) continue;
                Box b = top.get(i);
                System.arraycopy(file, b.start(), out, pos, b.size());
                pos += b.size();
            }
            return pos == out.length ? out : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Top-level/child boxes in [from, to); null if the sizes don't add up exactly. */
    private static List<Box> boxes(byte[] b, int from, int to) {
        List<Box> list = new ArrayList<>();
        int p = from;
        while (p + 8 <= to) {
            long size = u32(b, p);
            String type = new String(b, p + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (size == 1) {
                if (p + 16 > to) return null;
                size = ByteBuffer.wrap(b, p + 8, 8).getLong();
            } else if (size == 0) {
                size = to - p; // runs to the end
            }
            if (size < 8 || p + size > to) return null;
            list.add(new Box(type, p, (int) size));
            p += (int) size;
        }
        return p == to ? list : null;
    }

    private static boolean containsType(byte[] b, String type) {
        byte[] t = type.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        outer:
        for (int i = 4; i + 4 <= b.length; i++) {
            for (int k = 0; k < 4; k++) if (b[i + k] != t[k]) continue outer;
            return true;
        }
        return false;
    }

    /** Adds delta to every chunk offset (stco/co64) inside moov. False if a 32-bit offset would overflow. */
    private static boolean shiftOffsets(byte[] b, int from, int to, int delta) {
        List<Box> kids = boxes(b, from, to);
        if (kids == null) return false;
        for (Box k : kids) {
            int hdr = 8;
            if (CONTAINERS.contains(k.type())) {
                if (!shiftOffsets(b, k.start() + hdr, k.start() + k.size(), delta)) return false;
            } else if (k.type().equals("stco")) {
                int n = (int) u32(b, k.start() + 12);
                int p = k.start() + 16;
                if (p + 4L * n > k.start() + k.size()) return false;
                for (int i = 0; i < n; i++, p += 4) {
                    long v = u32(b, p) + delta;
                    if (v > 0xFFFFFFFFL) return false;
                    b[p] = (byte) (v >>> 24); b[p + 1] = (byte) (v >>> 16); b[p + 2] = (byte) (v >>> 8); b[p + 3] = (byte) v;
                }
            } else if (k.type().equals("co64")) {
                int n = (int) u32(b, k.start() + 12);
                int p = k.start() + 16;
                if (p + 8L * n > k.start() + k.size()) return false;
                ByteBuffer bb = ByteBuffer.wrap(b);
                for (int i = 0; i < n; i++, p += 8) bb.putLong(p, bb.getLong(p) + delta);
            }
        }
        return true;
    }

    private static long u32(byte[] b, int p) {
        return ((long) (b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }
}
