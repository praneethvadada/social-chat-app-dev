package com.socialmedia.admin.users;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Separate bean so @Transactional on sweep() applies (self-invocation would bypass the proxy). */
@Component
public class EnforcementScheduler {
    private static final Logger log = LoggerFactory.getLogger(EnforcementScheduler.class);
    private final EnforcementService service;
    private final com.socialmedia.admin.content.ContentModerationService content;
    public EnforcementScheduler(EnforcementService service, com.socialmedia.admin.content.ContentModerationService content) { this.service = service; this.content = content; }

    @Scheduled(fixedDelayString = "${enforcement.sweep-interval-ms:30000}", initialDelay = 15000)
    public void run() {
        try { service.sweep(); } catch (Exception e) { log.warn("Enforcement sweep failed: {}", e.getMessage()); }
        try { content.retryDirty(); } catch (Exception e) { log.warn("Content retry failed: {}", e.getMessage()); }
    }
}
