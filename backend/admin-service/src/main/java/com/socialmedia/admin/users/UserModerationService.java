package com.socialmedia.admin.users;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.reports.Report;
import com.socialmedia.admin.reports.ReportRepositories;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.security.TokenHasher;
import com.socialmedia.admin.settings.SettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class UserModerationService {
    /** Banning (and lifting a ban) is reserved for ADMIN and above. */
    static final int BAN_RANK = 80;
    static final Map<String, String> RESTRICT_TYPES = Map.of("POSTING", "POSTING_RESTRICTION", "COMMENTING", "COMMENT_RESTRICTION",
            "MESSAGING", "MESSAGING_RESTRICTION", "GROUP_CREATION", "GROUP_CREATION_RESTRICTION", "ACCOUNT", "ACCOUNT_RESTRICTION");

    private final DownstreamClient downstream;
    private final UserRepositories.Actions actions;
    private final UserRepositories.Notes notes;
    private final ReportRepositories.Reports reports;
    private final EnforcementService enforcement;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final com.socialmedia.admin.usernotify.UserNotifier notifier;

    public UserModerationService(DownstreamClient downstream, UserRepositories.Actions actions, UserRepositories.Notes notes,
                                 ReportRepositories.Reports reports, EnforcementService enforcement, AuditService audit, JdbcTemplate jdbc, SettingsService settings, com.socialmedia.admin.usernotify.UserNotifier notifier) {
        this.settings = settings; this.notifier = notifier;
        this.downstream = downstream; this.actions = actions; this.notes = notes; this.reports = reports; this.enforcement = enforcement; this.audit = audit; this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ reads
    @SuppressWarnings("unchecked")
    public Map<String, Object> list(Map<String, Object> params, AdminPrincipal actor) {
        Map<String, Object> res = downstream.listUsers(params);
        List<Map<String, Object>> items = (List<Map<String, Object>>) res.get("items");
        List<Long> ids = items.stream().map(i -> ((Number) i.get("id")).longValue()).toList();
        enrich(items, ids);
        items.forEach(i -> sanitize(i, actor));
        int size = ((Number) params.get("size")).intValue();
        long total = ((Number) res.get("totalItems")).longValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", params.get("page")); out.put("size", size);
        out.put("totalItems", total); out.put("totalPages", (int) Math.ceil(total / (double) size));
        return out;
    }

    private void enrich(List<Map<String, Object>> items, List<Long> ids) {
        if (ids.isEmpty()) return;
        Map<Long, Map<String, Object>> social = downstream.socialSummaries(ids);
        Map<Long, Long> warns = toMap(actions.warningCounts(ids)), viol = toMap(actions.violationCounts(ids)), recv = toMap(reports.receivedCounts(ids));
        for (Map<String, Object> i : items) {
            Long id = ((Number) i.get("id")).longValue();
            Map<String, Object> s = social.get(id);
            i.put("followers", s == null ? null : s.get("followers")); i.put("following", s == null ? null : s.get("following"));
            i.put("posts", s == null ? null : s.get("posts")); i.put("verified", s == null ? null : s.get("verified"));
            i.put("lastActive", s == null ? null : s.get("lastSeenAt"));
            i.put("warnings", warns.getOrDefault(id, 0L)); i.put("violations", viol.getOrDefault(id, 0L)); i.put("reportsReceived", recv.getOrDefault(id, 0L));
        }
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> m = new HashMap<>();
        for (Object[] r : rows) m.put((Long) r[0], (Long) r[1]);
        return m;
    }

    /** PII (email/phone) is only returned to roles holding users.pii.view; everyone else gets masked values. */
    private static void sanitize(Map<String, Object> u, AdminPrincipal actor) {
        if (actor.has("users.pii.view")) return;
        u.put("email", maskEmail((String) u.get("email")));
        u.put("phoneNumber", maskPhone((String) u.get("phoneNumber")));
    }
    static String maskEmail(String e) {
        if (e == null) return null;
        int at = e.indexOf('@');
        return at <= 1 ? "***" + (at < 0 ? "" : e.substring(at)) : e.charAt(0) + "***" + e.substring(at);
    }
    static String maskPhone(String p) { return p == null ? null : p.length() <= 4 ? "***" : "***" + p.substring(p.length() - 4); }

    @SuppressWarnings("unchecked")
    @Transactional
    public Map<String, Object> detail(Long id, AdminPrincipal actor) {
        Map<String, Object> u = downstream.getUser(id);
        if (u == null) throw new ApiException(HttpStatus.NOT_FOUND, "User not found");
        List<Map<String, Object>> single = new ArrayList<>(List.of(u));
        enrich(single, List.of(id));
        sanitize(u, actor);
        u.put("actions", actions.findByUserIdOrderByCreatedAtDesc(id).stream().map(UserModerationService::actionView).toList());
        u.put("reportsReceivedList", reports.findTop10ByReportedUserIdOrderByCreatedAtDesc(id).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId()); m.put("reportNumber", r.getReportNumber()); m.put("targetType", r.getTargetType());
            m.put("reason", r.getReason()); m.put("status", r.getStatus()); m.put("createdAt", r.getCreatedAt());
            return m;
        }).toList());
        u.put("reportsSubmitted", reports.countByReporterId(id));
        u.put("notes", notes.findByUserIdOrderByCreatedAtDesc(id).stream().map(n -> Map.of("id", n.getId(), "adminName", n.getAdminName(), "note", n.getNote(), "createdAt", n.getCreatedAt())).toList());
        u.put("appeals", jdbc.queryForList("select id, status, reason, created_at as createdAt from user_appeals where user_id = ? order by created_at desc limit 20", id));
        audit.record(new Entry("USER_VIEWED", "USER", String.valueOf(id), null, null, "pii=" + actor.has("users.pii.view"), null));
        return u;
    }

    static Map<String, Object> actionView(ModerationAction a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId()); m.put("type", a.getActionType()); m.put("reason", a.getReason()); m.put("status", a.getStatus());
        m.put("relatedReportId", a.getRelatedReportId()); m.put("issuedBy", a.getIssuedBy()); m.put("startAt", a.getStartAt());
        m.put("expiresAt", a.getExpiresAt()); m.put("internalNotes", a.getInternalNotes()); m.put("evidenceReference", a.getEvidenceReference());
        m.put("notificationMessage", a.getNotificationMessage()); m.put("reversalReason", a.getReversalReason()); m.put("createdAt", a.getCreatedAt());
        return m;
    }

    // --------------------------------------------------------------- commands
    public record Common(String reason, Long relatedReportId, String internalNotes, String notificationMessage, String idempotencyKey) {}

    @Transactional
    public List<Long> warn(Long userId, Common c, AdminPrincipal actor) {
        requireUser(userId);
        ModerationAction a = create(userId, "WARNING", c, actor, Instant.now(), null, null, null);
        audit.record(new Entry("USER_WARNED", "USER", String.valueOf(userId), c.relatedReportId(), null, "action=" + a.getId(), c.reason()));
        notifier.notify(userId, "WARNING", "ACTION", a.getId(), c.notificationMessage(), null, null);
        return List.of(a.getId());
    }

    @Transactional
    public List<Long> suspend(Long userId, Instant endAt, Common c, AdminPrincipal actor) {
        requireUser(userId);
        Instant now = Instant.now();
        if (endAt == null || !endAt.isAfter(now.plusSeconds(60))) throw new ApiException(HttpStatus.BAD_REQUEST, "End date must be in the future");
        int maxDays = settings.getInt(SettingsService.MAX_SUSPENSION_DAYS);
        if (endAt.isAfter(now.plus(Duration.ofDays(maxDays)))) throw new ApiException(HttpStatus.BAD_REQUEST, "A suspension cannot exceed " + maxDays + " days; use a ban for permanent removal");
        ModerationAction existing = replay(c); if (existing != null) return List.of(existing.getId());
        rejectIfActive(userId, "SUSPENSION", "BAN");
        ModerationAction a = create(userId, "SUSPENSION", c, actor, now, endAt, null, null);
        enforcement.markDirty(userId);
        audit.record(new Entry("USER_SUSPENDED", "USER", String.valueOf(userId), c.relatedReportId(), null, "action=" + a.getId() + ",until=" + endAt, c.reason()));
        notifier.notify(userId, "SUSPENDED", "ACTION", a.getId(), c.notificationMessage(), null, endAt);
        return List.of(a.getId());
    }

    @Transactional
    public List<Long> ban(Long userId, String confirmUsername, String evidenceReference, Common c, AdminPrincipal actor) {
        if (actor.rank() < BAN_RANK) throw new ApiException(HttpStatus.FORBIDDEN, "Permanent bans require an Admin or Super Admin");
        Map<String, Object> u = requireUser(userId);
        if (confirmUsername == null || !confirmUsername.equalsIgnoreCase(String.valueOf(u.get("username"))))
            throw new ApiException(HttpStatus.BAD_REQUEST, "Type the user's username exactly to confirm the ban");
        if (evidenceReference == null || evidenceReference.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "An evidence reference (e.g. a report number) is required");
        ModerationAction existing = replay(c); if (existing != null) return List.of(existing.getId());
        rejectIfActive(userId, "BAN");
        ModerationAction a = create(userId, "BAN", c, actor, Instant.now(), null, evidenceReference.trim(), null);
        enforcement.markDirty(userId);
        audit.record(new Entry("USER_BANNED", "USER", String.valueOf(userId), c.relatedReportId(), null, "action=" + a.getId(), c.reason()));
        notifier.notify(userId, "BANNED", "ACTION", a.getId(), c.notificationMessage(), null, null);
        return List.of(a.getId());
    }

    @Transactional
    public List<Long> restrict(Long userId, List<String> types, Instant expiresAt, Common c, AdminPrincipal actor) {
        requireUser(userId);
        if (types == null || types.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Choose at least one restriction");
        Instant now = Instant.now();
        if (expiresAt != null && !expiresAt.isAfter(now.plusSeconds(60))) throw new ApiException(HttpStatus.BAD_REQUEST, "Expiry must be in the future");
        List<Long> ids = new ArrayList<>();
        Map<String, Long> createdByType = new LinkedHashMap<>();
        for (String t : new LinkedHashSet<>(types)) {
            String actionType = RESTRICT_TYPES.get(t);
            if (actionType == null) throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown restriction: " + t);
            Common per = new Common(c.reason(), c.relatedReportId(), c.internalNotes(), c.notificationMessage(), c.idempotencyKey() == null ? null : c.idempotencyKey() + ":" + t);
            ModerationAction replayed = replay(per);
            if (replayed != null) { ids.add(replayed.getId()); continue; }
            if (hasActive(userId, actionType)) continue; // duplicate request must not stack a second identical restriction
            Long newId = create(userId, actionType, per, actor, now, expiresAt, null, null).getId();
            ids.add(newId); createdByType.put(t, newId);
        }
        if (ids.isEmpty()) throw new ApiException(HttpStatus.CONFLICT, "Those restrictions are already in effect");
        enforcement.markDirty(userId);
        audit.record(new Entry("USER_RESTRICTED", "USER", String.valueOf(userId), c.relatedReportId(), null, "types=" + types + ",until=" + expiresAt, c.reason()));
        List<String> features = createdByType.keySet().stream().filter(t -> !"ACCOUNT".equals(t)).map(UserModerationService::featureName).toList();
        if (!features.isEmpty()) notifier.notify(userId, "RESTRICTED", "ACTION", createdByType.entrySet().stream().filter(e -> !"ACCOUNT".equals(e.getKey())).findFirst().get().getValue(), c.notificationMessage(), String.join(", ", features), expiresAt);
        if (createdByType.containsKey("ACCOUNT")) notifier.notify(userId, "ACCOUNT_RESTRICTED", "ACTION", createdByType.get("ACCOUNT"), c.notificationMessage(), null, expiresAt);
        return ids;
    }

    /** Reverses the given actions (or every restrictive action in effect when actionIds is empty). */
    @Transactional
    public List<Long> restore(Long userId, List<Long> actionIds, String reason, AdminPrincipal actor) {
        requireUser(userId);
        Instant now = Instant.now();
        List<ModerationAction> targets = actions.findByUserIdAndStatus(userId, ModerationAction.ACTIVE).stream()
                .filter(a -> a.restrictionType() != null && a.isInEffect(now))
                .filter(a -> actionIds == null || actionIds.isEmpty() || actionIds.contains(a.getId())).toList();
        if (targets.isEmpty()) throw new ApiException(HttpStatus.CONFLICT, "Nothing to restore");
        if (targets.stream().anyMatch(a -> "BAN".equals(a.getActionType())) && actor.rank() < BAN_RANK)
            throw new ApiException(HttpStatus.FORBIDDEN, "Lifting a ban requires an Admin or Super Admin");
        for (ModerationAction a : targets) {
            a.setStatus(ModerationAction.REVERSED); a.setReversedBy(actor.id()); a.setReversedAt(now); a.setReversalReason(reason);
        }
        enforcement.markDirty(userId);
        audit.record(new Entry("USER_RESTORED", "USER", String.valueOf(userId), null, "actions=" + targets.stream().map(ModerationAction::getId).toList(), "REVERSED", reason));
        notifier.notify(userId, "RESTRICTION_LIFTED", "ACTION", targets.get(0).getId(), null, null, null);
        return targets.stream().map(ModerationAction::getId).toList();
    }

    public boolean unlockLogin(Long userId, String reason) {
        requireUser(userId);
        boolean wasLocked = downstream.unlockLogin(userId);
        audit.record(new Entry("USER_LOGIN_UNLOCKED", "USER", String.valueOf(userId), null, null, "wasLocked=" + wasLocked,
                reason == null || reason.isBlank() ? "Unlocked after failed login attempts" : reason));
        return wasLocked;
    }

    public int revokeSessions(Long userId, String reason) {
        requireUser(userId);
        int n = downstream.revokeSessions(userId);
        audit.record(new Entry("USER_SESSIONS_REVOKED", "USER", String.valueOf(userId), null, null, "revoked=" + n, reason));
        return n;
    }

    @Transactional
    public UserNote addNote(Long userId, String text, AdminPrincipal actor) {
        requireUser(userId);
        UserNote n = new UserNote();
        n.setUserId(userId); n.setAdminId(actor.id()); n.setAdminName(actor.name()); n.setNote(text);
        n = notes.save(n);
        audit.record(new Entry("USER_NOTE_ADDED", "USER", String.valueOf(userId), null, null, null, text));
        return n;
    }

    // ---------------------------------------------------------------- helpers
    private Map<String, Object> requireUser(Long id) {
        Map<String, Object> u = downstream.getUser(id);
        if (u == null) throw new ApiException(HttpStatus.NOT_FOUND, "User not found");
        return u;
    }

    private static String featureName(String restrictionKey) {
        return switch (restrictionKey) { case "POSTING" -> "posting"; case "COMMENTING" -> "commenting"; case "MESSAGING" -> "messaging"; case "GROUP_CREATION" -> "creating groups"; default -> restrictionKey.toLowerCase(); };
    }

    private ModerationAction replay(Common c) {
        return c.idempotencyKey() == null ? null : actions.findByIdempotencyKey(key(c.idempotencyKey())).orElse(null);
    }

    private static String key(String raw) { return TokenHasher.sha256(raw).substring(0, 64); }

    private boolean hasActive(Long userId, String actionType) {
        Instant now = Instant.now();
        return actions.findByUserIdAndStatus(userId, ModerationAction.ACTIVE).stream().anyMatch(a -> actionType.equals(a.getActionType()) && a.isInEffect(now));
    }

    private void rejectIfActive(Long userId, String... types) {
        for (String t : types) if (hasActive(userId, t)) throw new ApiException(HttpStatus.CONFLICT, "This user already has an active " + t.toLowerCase());
    }

    private ModerationAction create(Long userId, String type, Common c, AdminPrincipal actor, Instant start, Instant end, String evidence, String unused) {
        ModerationAction a = new ModerationAction();
        a.setTargetType("USER"); a.setTargetId(String.valueOf(userId)); a.setUserId(userId); a.setActionType(type);
        a.setReason(c.reason()); a.setRelatedReportId(c.relatedReportId()); a.setIssuedBy(actor.id());
        a.setStartAt(start); a.setExpiresAt(end); a.setInternalNotes(c.internalNotes()); a.setNotificationMessage(c.notificationMessage());
        a.setEvidenceReference(evidence);
        a.setIdempotencyKey(c.idempotencyKey() == null ? null : key(c.idempotencyKey()));
        return actions.save(a);
    }
}
