package com.socialmedia.admin.appeals;

import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.users.ModerationAction;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class AppealRulesTest {
    private static ModerationAction action(String type, String status, Instant created) {
        ModerationAction a = new ModerationAction();
        a.setActionType(type); a.setStatus(status);
        try { var f = ModerationAction.class.getDeclaredField("createdAt"); f.setAccessible(true); f.set(a, created); } catch (Exception e) { throw new RuntimeException(e); }
        return a;
    }

    @Test void recentActiveActionIsAppealable() {
        assertDoesNotThrow(() -> AppealService.validateAppealable(action("SUSPENSION", "ACTIVE", Instant.now().minus(Duration.ofDays(2))), Instant.now(), Duration.ofDays(30)));
    }
    @Test void expiredButWithinWindowIsAppealable() {
        assertDoesNotThrow(() -> AppealService.validateAppealable(action("SUSPENSION", "EXPIRED", Instant.now().minus(Duration.ofDays(10))), Instant.now(), Duration.ofDays(30)));
    }
    @Test void windowClosesAfterThirtyDays() {
        assertEquals(409, assertThrows(ApiException.class, () -> AppealService.validateAppealable(action("BAN", "ACTIVE", Instant.now().minus(Duration.ofDays(31))), Instant.now(), Duration.ofDays(30))).status().value());
    }
    @Test void alreadyReversedCannotBeAppealed() {
        assertThrows(ApiException.class, () -> AppealService.validateAppealable(action("SUSPENSION", "REVERSED", Instant.now()), Instant.now(), Duration.ofDays(30)));
    }
    @Test void restoreActionsAreNotAppealable() {
        assertEquals(400, assertThrows(ApiException.class, () -> AppealService.validateAppealable(action("CONTENT_RESTORE", "ACTIVE", Instant.now()), Instant.now(), Duration.ofDays(30))).status().value());
    }
}
