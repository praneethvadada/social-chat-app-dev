package com.socialmedia.admin.chats;

import com.socialmedia.admin.reports.Report;
import com.socialmedia.admin.reports.ReportRepositories;
import com.socialmedia.admin.users.DownstreamClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Pulls chat-message reports from chats-service. The feed is METADATA ONLY (ids, conversation type, reason, reporter's own
 * description). Message text is never copied into admin_db by ingestion.
 */
@Service
public class ChatReportIngestService {
    private static final Logger log = LoggerFactory.getLogger(ChatReportIngestService.class);
    private static final Map<String, String> CATEGORY = Map.of("SPAM", "SPAM", "HARASSMENT", "HARASSMENT", "HATE_SPEECH", "HATE_SPEECH",
            "NUDITY", "SEXUAL_CONTENT", "VIOLENCE", "THREATS_VIOLENCE", "SCAM", "FRAUD_SCAM", "IMPERSONATION", "IMPERSONATION", "CHILD_SAFETY", "CHILD_SAFETY", "OTHER", "OTHER");
    private static final Map<String, String> SEVERITY = Map.of("CHILD_SAFETY", "CRITICAL", "VIOLENCE", "CRITICAL", "NUDITY", "HIGH", "HATE_SPEECH", "HIGH",
            "HARASSMENT", "HIGH", "SCAM", "HIGH", "IMPERSONATION", "MEDIUM", "SPAM", "LOW", "OTHER", "LOW");
    private static final int BATCH = 200;
    private static final int CURSOR_ID = 2;

    private final DownstreamClient downstream;
    private final JdbcTemplate jdbc;
    private final ReportRepositories.Reports reports;

    public ChatReportIngestService(DownstreamClient downstream, JdbcTemplate jdbc, ReportRepositories.Reports reports) {
        this.downstream = downstream; this.jdbc = jdbc; this.reports = reports;
    }

    /** @return newly ingested count. Must be called through the proxy (own bean) so the transaction + cursor lock apply. */
    @Transactional
    public int sync() {
        long cursor = jdbc.queryForObject("select last_source_id from report_ingest_cursor where id = ? for update", Long.class, CURSOR_ID);
        int total = 0;
        while (true) {
            List<Map<String, Object>> rows = downstream.chatReportFeed(cursor, BATCH);
            if (rows == null || rows.isEmpty()) break;
            Set<Long> ids = new HashSet<>();
            for (Map<String, Object> r : rows) { ids.add(num(r.get("reporterId"))); ids.add(num(r.get("senderId"))); }
            Map<Long, String> names = downstream.usernames(ids);
            for (Map<String, Object> row : rows) {
                long sid = num(row.get("id"));
                if (!reports.existsBySourceAndSourceReportId("CHAT", sid)) { ingest(row, sid, names); total++; }
                cursor = Math.max(cursor, sid);
            }
            if (rows.size() < BATCH) break;
        }
        jdbc.update("update report_ingest_cursor set last_source_id = ? where id = ?", cursor, CURSOR_ID);
        if (total > 0) log.info("Ingested {} chat report(s)", total);
        return total;
    }

    private void ingest(Map<String, Object> row, long sid, Map<Long, String> names) {
        String reason = String.valueOf(row.get("reason"));
        String sev = SEVERITY.getOrDefault(reason, "LOW");
        Instant now = Instant.now();
        Report r = new Report();
        r.setSource("CHAT"); r.setSourceReportId(sid); r.setReportNumber(String.format("CRP-%06d", sid));
        r.setReporterId(num(row.get("reporterId"))); r.setReporterUsername(names.get(num(row.get("reporterId"))));
        r.setTargetType("MESSAGE"); r.setTargetId(num(row.get("messageId")));
        r.setReportedUserId(num(row.get("senderId"))); r.setReportedUsername(names.get(num(row.get("senderId"))));
        r.setReason(reason); r.setCategory(CATEGORY.getOrDefault(reason, "OTHER")); r.setDescription((String) row.get("details"));
        r.setSeverity(sev); r.applyPriority(sev);
        r.setEvidenceSnapshot(null); r.setEvidenceCapturedAt(null); // content deliberately NOT stored here
        r.setCreatedAt(parse(row.get("createdAt"), now)); r.setUpdatedAt(now);
        r = reports.save(r);
        jdbc.update("insert into chat_report_meta (report_id, conversation_id, conversation_type, conversation_name, message_id, sender_id, recipient_id) values (?,?,?,?,?,?,?)",
                r.getId(), row.get("conversationId"), row.get("conversationType"), row.get("conversationName"), r.getTargetId(), r.getReportedUserId(), row.get("recipientId"));
        if (reports.distinctReporters("MESSAGE", r.getTargetId()) >= 3) {
            for (Report o : reports.openForTarget("MESSAGE", r.getTargetId())) if (o.getPriorityRank() > 1) { o.applyPriority("HIGH"); o.setUpdatedAt(now); }
        }
    }

    private static long num(Object o) { return ((Number) o).longValue(); }
    private static Instant parse(Object v, Instant fallback) {
        try { return java.time.LocalDateTime.parse(String.valueOf(v)).toInstant(java.time.ZoneOffset.UTC); } catch (Exception e) { return fallback; }
    }
}
