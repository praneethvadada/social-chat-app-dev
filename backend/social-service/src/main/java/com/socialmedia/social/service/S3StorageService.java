package com.socialmedia.social.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class S3StorageService {

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;

    @Value("${aws.s3.bucket-name}")
    private String bucketName;

    @Value("${aws.s3.region}")
    private String region;

    private static final java.util.Map<String, String> ALLOWED_TYPES = java.util.Map.ofEntries(
            java.util.Map.entry(".jpg", "image/jpeg"), java.util.Map.entry(".jpeg", "image/jpeg"), java.util.Map.entry(".png", "image/png"),
            java.util.Map.entry(".gif", "image/gif"), java.util.Map.entry(".webp", "image/webp"), java.util.Map.entry(".heic", "image/heic"),
            java.util.Map.entry(".mp4", "video/mp4"), java.util.Map.entry(".mov", "video/quicktime"), java.util.Map.entry(".webm", "video/webm"),
            java.util.Map.entry(".3gp", "video/3gpp"), java.util.Map.entry(".mkv", "video/x-matroska"),
            java.util.Map.entry(".m4a", "audio/mp4"), java.util.Map.entry(".aac", "audio/aac"), java.util.Map.entry(".mp3", "audio/mpeg"),
            java.util.Map.entry(".wav", "audio/wav"), java.util.Map.entry(".ogg", "audio/ogg"), java.util.Map.entry(".opus", "audio/opus"),
            java.util.Map.entry(".amr", "audio/amr"),
            java.util.Map.entry(".pdf", "application/pdf"), java.util.Map.entry(".txt", "text/plain"),
            java.util.Map.entry(".doc", "application/msword"),
            java.util.Map.entry(".docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            java.util.Map.entry(".xls", "application/vnd.ms-excel"),
            java.util.Map.entry(".xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            java.util.Map.entry(".ppt", "application/vnd.ms-powerpoint"),
            java.util.Map.entry(".pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            java.util.Map.entry(".zip", "application/zip"), java.util.Map.entry(".heif", "image/heif"),
            java.util.Map.entry(".3gpp", "video/3gpp"), java.util.Map.entry(".csv", "text/csv"), java.util.Map.entry(".rtf", "application/rtf"));

    private static final java.util.Set<String> FAST_START_EXTS = java.util.Set.of(".mp4", ".mov", ".3gp", ".3gpp", ".m4a");

    public String storeFile(MultipartFile file) {
        return storeFile(file, null);
    }

    /** Stores the upload after checking its extension against an allowlist; the content type is set from the extension, never trusted from the client. */
    public String storeFile(MultipartFile file, Long ownerUserId) {
        String originalFileName = StringUtils.cleanPath(file.getOriginalFilename());
        
        try {
            if (originalFileName.contains("..")) {
                throw new RuntimeException("Invalid file path: " + originalFileName);
            }
            
            // Extract file extension
            String fileExtension = "";
            if (originalFileName.contains(".")) {
                fileExtension = originalFileName.substring(originalFileName.lastIndexOf(".")).toLowerCase();
            }
            if (!ALLOWED_TYPES.containsKey(fileExtension)) {
                throw new IllegalArgumentException("This file type is not allowed");
            }
            
            // Generate unique filename
            String uniqueFileName = UUID.randomUUID().toString() + fileExtension;
            
            // Determine content type
            String contentType = ALLOWED_TYPES.get(fileExtension);
            
            // Upload to S3
            PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(uniqueFileName)
                    .contentType(contentType)
                    .metadata(ownerUserId == null ? java.util.Map.of() : java.util.Map.of("owner", String.valueOf(ownerUserId)))
                    .build();
            
            RequestBody body = RequestBody.fromInputStream(file.getInputStream(), file.getSize());
            // Videos: put the index in front so phones can start playing before the whole file arrives.
            if (FAST_START_EXTS.contains(fileExtension) && file.getSize() <= 80L * 1024 * 1024) {
                byte[] reordered = com.socialmedia.social.media.VideoFastStart.apply(file.getBytes());
                if (reordered != null) {
                    body = RequestBody.fromBytes(reordered);
                    log.info("Video {} reordered for fast start", uniqueFileName);
                }
            }
            s3Client.putObject(putObjectRequest, body);
            
            // Return ONLY the S3 key (not full URL)
            log.info("File uploaded successfully to S3 with key: {}", uniqueFileName);
            
            return uniqueFileName;
        } catch (IOException ex) {
            log.error("Could not store file " + originalFileName, ex);
            throw new RuntimeException("Could not store file " + originalFileName + ". Please try again!", ex);
        }
    }

    /** True only if the object was uploaded by this user (recorded as owner metadata at upload). Older files have no owner and are not deletable here. */
    public boolean isOwnedBy(String fileUrl, Long userId) {
        try {
            var head = s3Client.headObject(HeadObjectRequest.builder().bucket(bucketName).key(extractFileNameFromUrl(fileUrl)).build());
            return userId != null && String.valueOf(userId).equals(head.metadata().get("owner"));
        } catch (Exception e) {
            return false;
        }
    }

    public void deleteFile(String fileUrl) {
        try {
            // Extract the file key from the URL
            String fileName = extractFileNameFromUrl(fileUrl);
            
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(fileName)
                    .build();
            
            s3Client.deleteObject(deleteObjectRequest);
            for (int w : new int[]{160, 640, 1080}) { // resized copies made by MediaController
                try {
                    s3Client.deleteObject(b -> b.bucket(bucketName).key("variants/w" + w + "/" + fileName));
                } catch (Exception ignored) { }
            }
            log.info("File deleted successfully from S3: {}", fileName);
        } catch (Exception ex) {
            log.error("Could not delete file " + fileUrl, ex);
            throw new RuntimeException("Could not delete file " + fileUrl, ex);
        }
    }

    public boolean fileExists(String fileUrl) {
        try {
            String fileName = extractFileNameFromUrl(fileUrl);
            
            HeadObjectRequest headObjectRequest = HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(fileName)
                    .build();
            
            s3Client.headObject(headObjectRequest);
            return true;
        } catch (NoSuchKeyException ex) {
            return false;
        }
    }

    private String extractFileNameFromUrl(String fileUrl) {
        // Extract filename from URL like: https://bucket.s3.region.amazonaws.com/filename.jpg
        int q = fileUrl.indexOf('?');
        if (q >= 0) fileUrl = fileUrl.substring(0, q);
        if (fileUrl.contains("/")) {
            return fileUrl.substring(fileUrl.lastIndexOf("/") + 1);
        }
        return fileUrl;
    }

    /** True for any URL this service itself would have generated for this bucket. */
    public boolean isS3Url(String url) {
        if (url == null || url.isEmpty()) return false;
        String prefix = String.format("https://%s.s3.%s.amazonaws.com/", bucketName, region);
        return url.startsWith(prefix);
    }

    /**
     * Turns a raw S3 URL into a short-lived signed one — required now that
     * the bucket itself is private (Block Public Access on): a raw URL
     * would just 403 for any client. See S3UrlPresigningAdvice, which
     * calls this on every outgoing response automatically rather than
     * requiring each controller/service to remember to call it.
     */
    public String presign(String fileUrl) {
        String key = extractFileNameFromUrl(fileUrl);
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofHours(1))
                .getObjectRequest(b -> b.bucket(bucketName).key(key))
                .build();
        return s3Presigner.presignGetObject(presignRequest).url().toString();
    }
}
