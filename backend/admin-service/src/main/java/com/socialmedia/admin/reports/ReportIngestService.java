package com.socialmedia.admin.reports;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Pulls user-filed reports from social-service into admin_db. Idempotent (unique source_report_id) and resumable
 * (cursor row), so overlapping/duplicate runs are harmless. Evidence is snapshotted at ingestion so it survives
 * later deletion of the reported content.
 */
@Service
public class ReportIngestService {
    private static final Logger log = LoggerFactory.getLogger(ReportIngestService.class);
    private static final ParameterizedTypeReference<List<Map<String, Object>>> ROWS = new ParameterizedTypeReference<>() {};
    private static final Map<String, String> CATEGORY = Map.of("SPAM", "SPAM", "HARASSMENT", "HARASSMENT", "HATE_SPEECH", "HATE_SPEECH",
            "NUDITY", "SEXUAL_CONTENT", "VIOLENCE", "THREATS_VIOLENCE", "SCAM", "FRAUD_SCAM", "IMPERSONATION", "IMPERSONATION", "CHILD_SAFETY", "CHILD_SAFETY", "OTHER", "OTHER");
    private static final Map<String, String> SEVERITY = Map.of("CHILD_SAFETY", "CRITICAL", "VIOLENCE", "CRITICAL", "NUDITY", "HIGH", "HATE_SPEECH", "HIGH",
            "HARASSMENT", "HIGH", "SCAM", "HIGH", "IMPERSONATION", "MEDIUM", "SPAM", "LOW", "OTHER", "LOW");
    private static final int BATCH = 200;

    private final RestClient social;
    private final JdbcTemplate jdbc;
    private final ReportRepositories.Reports reports;
    private final ObjectMapper mapper;

    public ReportIngestService(@Value("${services.social-url}") String url, @Value("${internal.service.secret}") String secret,
                               JdbcTemplate jdbc, ReportRepositories.Reports reports, ObjectMapper mapper) {
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(3000); f.setReadTimeout(10000);
        this.social = RestClient.builder().baseUrl(url).requestFactory(f).defaultHeader("X-Internal-Secret", secret).build();
        this.jdbc = jdbc; this.reports = reports; this.mapper = mapper;
    }

    /** @return number of newly ingested reports */
    @Transactional
    public int sync() {
        // Lock the cursor row so two instances never ingest the same window concurrently.
        long cursor = jdbc.queryForObject("select last_source_id from report_ingest_cursor where id = 1 for update", Long.class);
        int total = 0;
        while (true) {
            List<Map<String, Object>> rows = social.get().uri("/internal/admin/reports?afterId={a}&limit={l}", cursor, BATCH).retrieve().body(ROWS);
            if (rows == null || rows.isEmpty()) break;
            for (Map<String, Object> row : rows) {
                long sid = ((Number) row.get("id")).longValue();
                if (!reports.existsBySourceAndSourceReportId("SOCIAL", sid)) { ingest(row, sid); total++; }
                cursor = Math.max(cursor, sid);
            }
            if (rows.size() < BATCH) break;
        }
        jdbc.update("update report_ingest_cursor set last_source_id = ? where id = 1", cursor);
        if (total > 0) log.info("Ingested {} new report(s)", total);
        return total;
    }

    private void ingest(Map<String, Object> row, long sid) {
        String reason = String.valueOf(row.get("reason"));
        String sev = SEVERITY.getOrDefault(reason, "LOW");
        Instant now = Instant.now();
        Report r = new Report();
        r.setSourceReportId(sid); r.setReportNumber(String.format("RPT-%06d", sid));
        r.setReporterId(((Number) row.get("reporterId")).longValue());
        r.setReporterUsername((String) row.get("reporterUsername"));
        r.setTargetType((String) row.get("targetType")); r.setTargetId(((Number) row.get("targetId")).longValue());
        r.setReportedUserId(((Number) row.get("reportedUserId")).longValue());
        r.setReportedUsername((String) row.get("reportedUsername"));
        r.setReason(reason); r.setCategory(CATEGORY.getOrDefault(reason, "OTHER"));
        r.setDescription((String) row.get("details"));
        r.setSeverity(sev); r.applyPriority(sev);
        try { r.setEvidenceSnapshot(mapper.writeValueAsString(row.get("snapshot"))); } catch (Exception e) { r.setEvidenceSnapshot(null); }
        r.setEvidenceCapturedAt(now);
        r.setCreatedAt(parse(row.get("createdAt"), now)); r.setUpdatedAt(now);
        reports.save(r);
        // Several independent reporters on one target raise the priority of its open reports to at least HIGH.
        if (reports.distinctReporters(r.getTargetType(), r.getTargetId()) >= 3) {
            for (Report o : reports.openForTarget(r.getTargetType(), r.getTargetId())) {
                if (o.getPriorityRank() > 1) { o.applyPriority("HIGH"); o.setUpdatedAt(now); }
            }
        }
    }

    private static Instant parse(Object v, Instant fallback) {
        try { return java.time.LocalDateTime.parse(String.valueOf(v)).toInstant(java.time.ZoneOffset.UTC); } catch (Exception e) { return fallback; }
    }
}
