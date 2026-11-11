package com.socialmedia.admin.content;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class ContentController {
    private final ContentModerationService service;
    public ContentController(ContentModerationService service) { this.service = service; }

    public record ActionBody(@NotBlank @Size(min = 3, max = 1000) String reason, Long relatedReportId, @Size(max = 1000) String internalNotes) {}
    public record ReviewBody(@Size(max = 1000) String note) {}

    private static Map<String, Object> params(String q, String status, Long userId, boolean reported, String sort, String dir, int page, int size) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("q", q); p.put("moderationStatus", status); p.put("userId", userId); p.put("reported", reported);
        p.put("sort", sort); p.put("dir", dir); p.put("page", Math.max(page, 0)); p.put("size", Math.min(Math.max(size, 1), 100));
        return p;
    }

    // ------------------------------------------------------------------ posts
    @GetMapping("/posts")
    @PreAuthorize("hasAuthority('PERM_posts.moderate')")
    public Map<String, Object> posts(@RequestParam(required = false) String q, @RequestParam(required = false) String moderationStatus,
                                     @RequestParam(required = false) Long userId, @RequestParam(required = false) String visibility,
                                     @RequestParam(required = false) String mediaType, @RequestParam(defaultValue = "false") boolean reported,
                                     @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                     @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        Map<String, Object> p = params(q, moderationStatus, userId, reported, sort, dir, page, size);
        p.put("visibility", visibility); p.put("mediaType", mediaType);
        return service.list("POST", p);
    }

    @GetMapping("/posts/{id}")
    @PreAuthorize("hasAuthority('PERM_posts.moderate')")
    public Map<String, Object> post(@PathVariable Long id) { return service.detail("POST", id); }

    @PostMapping("/posts/{id}/{op}")
    @PreAuthorize("hasAuthority('PERM_posts.moderate')")
    public Map<String, Object> postAction(@PathVariable Long id, @PathVariable String op, @Valid @RequestBody ActionBody b,
                                          @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return run("POST", id, op, b, key, a);
    }

    @PostMapping("/posts/{id}/review")
    @PreAuthorize("hasAuthority('PERM_posts.moderate')")
    public Map<String, Object> reviewPost(@PathVariable Long id, @Valid @RequestBody ReviewBody b, @AuthenticationPrincipal AdminPrincipal a) {
        service.markReviewed("POST", id, b.note(), a); return Map.of("reviewed", true);
    }

    // --------------------------------------------------------------- comments
    @GetMapping("/comments")
    @PreAuthorize("hasAuthority('PERM_comments.moderate')")
    public Map<String, Object> comments(@RequestParam(required = false) String q, @RequestParam(required = false) String moderationStatus,
                                        @RequestParam(required = false) Long userId, @RequestParam(required = false) Long postId,
                                        @RequestParam(defaultValue = "false") boolean reported,
                                        @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        Map<String, Object> p = params(q, moderationStatus, userId, reported, sort, dir, page, size);
        p.put("postId", postId);
        return service.list("COMMENT", p);
    }

    @GetMapping("/comments/{id}")
    @PreAuthorize("hasAuthority('PERM_comments.moderate')")
    public Map<String, Object> comment(@PathVariable Long id) { return service.detail("COMMENT", id); }

    @PostMapping("/comments/{id}/{op}")
    @PreAuthorize("hasAuthority('PERM_comments.moderate')")
    public Map<String, Object> commentAction(@PathVariable Long id, @PathVariable String op, @Valid @RequestBody ActionBody b,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return run("COMMENT", id, op, b, key, a);
    }

    @PostMapping("/comments/{id}/review")
    @PreAuthorize("hasAuthority('PERM_comments.moderate')")
    public Map<String, Object> reviewComment(@PathVariable Long id, @Valid @RequestBody ReviewBody b, @AuthenticationPrincipal AdminPrincipal a) {
        service.markReviewed("COMMENT", id, b.note(), a); return Map.of("reviewed", true);
    }

    // ---------------------------------------------------------------- stories
    @GetMapping("/stories")
    @PreAuthorize("hasAuthority('PERM_stories.moderate')")
    public Map<String, Object> stories(@RequestParam(required = false) String q, @RequestParam(required = false) String moderationStatus,
                                       @RequestParam(required = false) Long userId, @RequestParam(required = false) String storyType,
                                       @RequestParam(defaultValue = "false") boolean reported,
                                       @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        Map<String, Object> p = params(q, moderationStatus, userId, reported, sort, dir, page, size);
        p.put("storyType", storyType);
        return service.list("STORY", p);
    }

    @GetMapping("/stories/{id}")
    @PreAuthorize("hasAuthority('PERM_stories.moderate')")
    public Map<String, Object> story(@PathVariable Long id) { return service.detail("STORY", id); }

    @PostMapping("/stories/{id}/{op}")
    @PreAuthorize("hasAuthority('PERM_stories.moderate')")
    public Map<String, Object> storyAction(@PathVariable Long id, @PathVariable String op, @Valid @RequestBody ActionBody b,
                                           @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return run("STORY", id, op, b, key, a);
    }

    @PostMapping("/stories/{id}/review")
    @PreAuthorize("hasAuthority('PERM_stories.moderate')")
    public Map<String, Object> reviewStory(@PathVariable Long id, @Valid @RequestBody ReviewBody b, @AuthenticationPrincipal AdminPrincipal a) {
        service.markReviewed("STORY", id, b.note(), a); return Map.of("reviewed", true);
    }

    /** The decision is committed before enforcement is pushed; the response reports honestly whether the push landed. */
    private Map<String, Object> run(String type, Long id, String op, ActionBody b, String key, AdminPrincipal a) {
        Long actionId = service.act(type, id, op.toUpperCase(), new ContentModerationService.Input(b.reason(), b.relatedReportId(), b.internalNotes(), key), a);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actionId", actionId); m.put("enforcement", service.trySync(type, id) ? "APPLIED" : "PENDING_RETRY");
        return m;
    }
}
