package com.socialmedia.social.media;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds and checks the app's own media links:
 *   {base}/media/{key}?e={expiry}&s={signature}
 * The app adds "&w=160|640|1080" to ask for a smaller copy of a photo.
 *
 * Unlike a 1-hour S3 presigned link (new on every response, so phones could
 * never reuse a downloaded photo), this link stays the same for weeks: the
 * expiry is rounded to a 15-day window, so the same photo gets the same link
 * and phones and the server cache keep it. A link stops working 15-30 days
 * after it was handed out. The same rules live in social-chats-service's
 * MediaLinks; both sign with INTERNAL_SERVICE_SECRET.
 */
@Component
public class MediaLinks {

    public static final long WINDOW_SECONDS = 15L * 24 * 3600;
    public static final Set<String> IMAGE_EXTS = Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp", ".heic", ".heif", ".bmp");

    /** Any S3 link to an object (any bucket/region, with or without a presign query). */
    private static final Pattern S3_URL = Pattern.compile("^https://[a-z0-9.-]+\\.s3[.-][a-z0-9-]*\\.?amazonaws\\.com/([^?#]+)(?:[?#].*)?$");
    /** Our own media links (any host), so a link that got stored by mistake is re-signed instead of expiring. */
    private static final Pattern MEDIA_URL = Pattern.compile("^https?://[^/]+(?:/api/social)?/media/([^?#]+)(?:[?#].*)?$");
    private static final Pattern SAFE_KEY = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,200}$");

    private final byte[] secret;
    private final String base;

    public MediaLinks(@Value("${internal.service.secret}") String secret,
                      @Value("${media.public-base-url:https://www.api.rchat.revolutionworldinc.com/api/social}") String base) {
        this.secret = ("media-v1:" + secret).getBytes(StandardCharsets.UTF_8);
        this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    /** The object key inside a raw S3 link or one of our media links; null for anything else. */
    public static String keyOf(String url) {
        if (url == null || url.isEmpty()) return null;
        Matcher m = S3_URL.matcher(url);
        if (!m.matches()) m = MEDIA_URL.matcher(url);
        if (!m.matches()) return null;
        String key = URLDecoder.decode(m.group(1), StandardCharsets.UTF_8);
        return isSafeKey(key) ? key : null;
    }

    public static boolean isSafeKey(String key) {
        return key != null && SAFE_KEY.matcher(key).matches() && !key.contains("..");
    }

    public static boolean isImageKey(String key) {
        int dot = key.lastIndexOf('.');
        return dot >= 0 && IMAGE_EXTS.contains(key.substring(dot).toLowerCase());
    }

    /** True for a link this server handed out (stored somewhere by mistake). */
    public boolean isOwnLink(String text) {
        return text != null && text.startsWith(base + "/media/");
    }

    /** Stable signed link for an object key. */
    public String linkFor(String key) {
        long now = System.currentTimeMillis() / 1000;
        long expiry = (now / WINDOW_SECONDS + 2) * WINDOW_SECONDS;
        return base + "/media/" + key + "?e=" + expiry + "&s=" + sign(key, expiry);
    }

    public boolean isValid(String key, long expiry, String sig) {
        if (sig == null || expiry < System.currentTimeMillis() / 1000) return false;
        return MessageDigest.isEqual(sign(key, expiry).getBytes(StandardCharsets.US_ASCII),
                sig.getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String key, long expiry) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] h = mac.doFinal((key + ":" + expiry).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(h).substring(0, 22);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
