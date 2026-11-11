package com.socialmedia.admin.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** RFC 6238 time-based one-time passwords (HMAC-SHA1, 30 s steps, 6 digits), compatible with Google Authenticator, Authy, 1Password, etc. */
public final class Totp {
    public static final int STEP_SECONDS = 30, DIGITS = 6;
    private static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RNG = new SecureRandom();
    private Totp() {}

    public static String newSecret() {
        byte[] b = new byte[20];
        RNG.nextBytes(b);
        return base32(b);
    }

    public static long stepAt(long epochSeconds) { return epochSeconds / STEP_SECONDS; }

    public static String code(String base32Secret, long step) { return code(unbase32(base32Secret), step, DIGITS); }

    static String code(byte[] key, long step, int digits) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int o = h[h.length - 1] & 0x0f;
            int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 0xff) << 16) | ((h[o + 2] & 0xff) << 8) | (h[o + 3] & 0xff);
            int mod = 1; for (int i = 0; i < digits; i++) mod *= 10;
            return String.format("%0" + digits + "d", bin % mod);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /**
     * @return the accepted time step, or -1. Allows one step of clock drift either way, and refuses any step that is not
     * strictly newer than {@code lastUsedStep}, so an intercepted code cannot be replayed.
     */
    public static long verify(String base32Secret, String submitted, long nowStep, long lastUsedStep) {
        if (submitted == null || !submitted.matches("\\d{6}")) return -1;
        long match = -1;
        for (long s = nowStep - 1; s <= nowStep + 1; s++) { // always evaluate all three: timing does not reveal which one matched
            boolean eq = MessageDigest.isEqual(code(base32Secret, s).getBytes(), submitted.getBytes());
            if (eq && s > lastUsedStep) match = Math.max(match, s);
        }
        return match;
    }

    public static String otpauthUri(String issuer, String account, String secret) {
        return "otpauth://totp/" + enc(issuer) + ":" + enc(account) + "?secret=" + secret + "&issuer=" + enc(issuer) + "&algorithm=SHA1&digits=6&period=30";
    }
    private static String enc(String s) { return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"); }

    static String base32(byte[] in) {
        StringBuilder sb = new StringBuilder(); int buf = 0, bits = 0;
        for (byte x : in) { buf = (buf << 8) | (x & 0xff); bits += 8; while (bits >= 5) { sb.append(B32.charAt((buf >> (bits - 5)) & 31)); bits -= 5; } }
        if (bits > 0) sb.append(B32.charAt((buf << (5 - bits)) & 31));
        return sb.toString();
    }
    static byte[] unbase32(String s) {
        String t = s.replace(" ", "").replace("=", "").toUpperCase();
        ByteBuffer out = ByteBuffer.allocate(t.length() * 5 / 8 + 1); int buf = 0, bits = 0;
        for (char c : t.toCharArray()) { int v = B32.indexOf(c); if (v < 0) throw new IllegalArgumentException("bad base32"); buf = (buf << 5) | v; bits += 5; if (bits >= 8) { out.put((byte) ((buf >> (bits - 8)) & 0xff)); bits -= 8; } }
        byte[] r = new byte[out.position()]; out.flip(); out.get(r); return r;
    }
}
