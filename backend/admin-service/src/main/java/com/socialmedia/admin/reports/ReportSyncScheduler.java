package com.socialmedia.admin.reports;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Separate bean so the call goes through the Spring proxy and ReportIngestService.sync() really runs in a transaction. */
@Component
public class ReportSyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(ReportSyncScheduler.class);
    private final ReportIngestService ingest;
    private final com.socialmedia.admin.chats.ChatReportIngestService chatIngest;
    private final com.socialmedia.admin.groups.GroupReportIngestService groupIngest;

    public ReportSyncScheduler(ReportIngestService ingest, com.socialmedia.admin.chats.ChatReportIngestService chatIngest, com.socialmedia.admin.groups.GroupReportIngestService groupIngest) { this.ingest = ingest; this.chatIngest = chatIngest; this.groupIngest = groupIngest; }

    @Scheduled(fixedDelayString = "${reports.sync-interval-ms:30000}", initialDelay = 10000)
    public void run() {
        try { ingest.sync(); } catch (Exception e) { log.warn("Report sync skipped: {}", e.getMessage()); }
        try { chatIngest.sync(); } catch (Exception e) { log.warn("Chat report sync skipped: {}", e.getMessage()); }
        try { groupIngest.sync(); } catch (Exception e) { log.warn("Group report sync skipped: {}", e.getMessage()); }
    }
}
