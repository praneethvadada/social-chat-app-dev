package com.socialmedia.social.media;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * GET /media/{key}?e=&s=[&w=160|640|1080]
 *
 * Photos with w: returns a resized copy (made once, then kept in S3 under
 * variants/w{w}/{key}), with a one-year cache header, so nginx and the phone
 * keep it and the photo is downloaded once at the size it is shown.
 * Everything else (no w, videos, audio, files, GIFs): a short redirect to a
 * presigned S3 link, so video players can still seek (Range requests go
 * straight to S3) and big files don't pass through this server.
 * No login is needed: the signature in the link is the permission, the same
 * way a presigned S3 link was before.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class MediaController {

    private static final int[] WIDTHS = {160, 640, 1080};
    private static final long MAX_ORIGINAL_BYTES = 30L * 1024 * 1024;

    private final MediaLinks links;
    private final S3Client s3;
    private final S3Presigner presigner;
    private final Semaphore resizeSlots = new Semaphore(3);

    @Value("${aws.s3.bucket-name}")
    private String bucket;

    @GetMapping("/media/{key:.+}")
    public ResponseEntity<?> get(@PathVariable String key,
                                 @RequestParam(name = "e", defaultValue = "0") long expiry,
                                 @RequestParam(name = "s", required = false) String sig,
                                 @RequestParam(name = "w", required = false) Integer w) {
        if (!MediaLinks.isSafeKey(key) || !links.isValid(key, expiry, sig)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(CacheControl.noStore()).build();
        }
        if (w != null && MediaLinks.isImageKey(key)) {
            int width = snap(w);
            try {
                ResponseEntity<byte[]> variant = variant(key, width);
                if (variant != null) return variant;
            } catch (NoSuchKeyException e) {
                return ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build();
            } catch (Exception e) {
                log.warn("[MEDIA] could not make w{} of {}: {}", width, key, e.toString());
            }
        }
        return redirectToOriginal(key);
    }

    private static int snap(int w) {
        for (int x : WIDTHS) if (w <= x) return x;
        return WIDTHS[WIDTHS.length - 1];
    }

    /** The resized photo, or null when the original should be used as it is (GIF, unreadable format, too big). */
    private ResponseEntity<byte[]> variant(String key, int width) throws Exception {
        String variantKey = "variants/w" + width + "/" + key;
        try {
            ResponseBytes<GetObjectResponse> got = s3.getObjectAsBytes(b -> b.bucket(bucket).key(variantKey));
            return imageResponse(got.asByteArray(), got.response().contentType());
        } catch (S3Exception notMadeYet) {
            // Not made yet. Without s3:ListBucket, S3 answers 403 (not 404) for a missing key.
            if (notMadeYet.statusCode() != 404 && notMadeYet.statusCode() != 403) throw notMadeYet;
        }
        if (key.toLowerCase().endsWith(".gif")) return null; // keep animation
        if (!resizeSlots.tryAcquire(20, TimeUnit.SECONDS)) return null;
        try {
            ResponseBytes<GetObjectResponse> original = s3.getObjectAsBytes(b -> b.bucket(bucket).key(key));
            Long size = original.response().contentLength();
            if (size != null && size > MAX_ORIGINAL_BYTES) return null;
            ImageResizer.Result out = ImageResizer.resize(original.asByteArray(), width);
            if (out == null) return null;
            s3.putObject(PutObjectRequest.builder().bucket(bucket).key(variantKey).contentType(out.contentType()).build(),
                    RequestBody.fromBytes(out.bytes()));
            log.info("[MEDIA] made w{} of {} ({} -> {} bytes)", width, key, size, out.bytes().length);
            return imageResponse(out.bytes(), out.contentType());
        } finally {
            resizeSlots.release();
        }
    }

    private static ResponseEntity<byte[]> imageResponse(byte[] bytes, String contentType) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .contentType(MediaType.parseMediaType(contentType == null ? "image/jpeg" : contentType))
                .body(bytes);
    }

    private ResponseEntity<?> redirectToOriginal(String key) {
        URI target = URI.create(presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofHours(2))
                .getObjectRequest(b -> b.bucket(bucket).key(key))
                .build()).url().toString());
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(target)
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3000")
                .build();
    }
}
