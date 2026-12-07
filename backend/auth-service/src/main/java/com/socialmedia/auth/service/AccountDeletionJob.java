package com.socialmedia.auth.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every 30 minutes: reminder emails for accounts 2 days from deletion, and the purge for those whose 7 days are up. */
@Component
public class AccountDeletionJob {
    private final AuthService authService;

    public AccountDeletionJob(AuthService authService) {
        this.authService = authService;
    }

    @Scheduled(fixedDelay = 1_800_000, initialDelay = 120_000)
    public void run() {
        authService.processScheduledDeletions();
    }
}
