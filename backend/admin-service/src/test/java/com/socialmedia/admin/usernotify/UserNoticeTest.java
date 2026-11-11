package com.socialmedia.admin.usernotify;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UserNoticeTest {
    private static final Instant END = Instant.parse("2026-12-01T10:30:00Z");
    private static final List<String> ALL = List.of("WARNING", "SUSPENDED", "BANNED", "RESTRICTED", "ACCOUNT_RESTRICTED", "RESTRICTION_LIFTED", "SUSPENSION_ENDED", "RESTRICTION_ENDED",
            "CONTENT_HIDDEN", "CONTENT_REMOVED", "CONTENT_RESTRICTED", "CONTENT_RESTORED", "GROUP_RESTRICTED", "GROUP_SUSPENDED", "GROUP_RESTORED",
            "APPEAL_INFO_REQUESTED", "APPEAL_APPROVED", "APPEAL_REDUCED", "APPEAL_REJECTED");

    @Test void everyEventProducesATitleAndBodyWithTheReferenceNumber() {
        for (String e : ALL) {
            var n = UserNotice.build(e, "msg", "post", END, 42);
            assertFalse(n.title().isBlank(), e); assertTrue(n.body().contains("#42"), e + " lacks a reference");
            assertTrue(n.body().length() <= 950 && n.title().length() <= 150, e);
        }
    }
    @Test void unknownEventIsRejected() { assertThrows(IllegalArgumentException.class, () -> UserNotice.build("NOPE", null, null, null, 1)); }

    @Test void eventsPeopleCannotSeeInTheAppAreEmailed() {
        for (String e : List.of("SUSPENDED", "BANNED", "ACCOUNT_RESTRICTED", "SUSPENSION_ENDED", "APPEAL_INFO_REQUESTED", "APPEAL_APPROVED", "APPEAL_REJECTED"))
            assertTrue(UserNotice.build(e, null, "x", END, 1).email(), e);
        for (String e : List.of("WARNING", "CONTENT_HIDDEN", "CONTENT_REMOVED", "GROUP_RESTRICTED"))
            assertFalse(UserNotice.build(e, null, "x", END, 1).email(), e);
    }

    @Test void suspensionTellsTheEndDateAndOffersAnAppeal() {
        var n = UserNotice.build("SUSPENDED", null, null, END, 7);
        assertTrue(n.body().contains("1 Dec 2026 at 10:30 UTC")); assertTrue(n.body().contains("appeal"));
    }
    @Test void groupNamesKeepTheirCapitalisation() {
        for (String e : List.of("GROUP_RESTRICTED", "GROUP_SUSPENDED", "GROUP_RESTORED"))
            assertTrue(UserNotice.build(e, null, "Local Marketplace", null, 5).body().contains("\"Local Marketplace\""), e);
    }
    @Test void aBanHasNoEndDate() { assertFalse(UserNotice.build("BANNED", null, null, null, 7).body().contains("until")); }

    // The message the admin wrote FOR the user is included; anything else the admin typed is never passed in at all.
    @Test void adminMessageForTheUserIsIncludedAndCleaned() {
        var n = UserNotice.build("WARNING", "Please stop posting  <b>spam</b>\nthanks", null, null, 3);
        assertTrue(n.body().contains("Please stop posting bspam/b thanks") || n.body().contains("Please stop posting"), n.body());
        assertFalse(n.body().contains("<")); assertFalse(n.body().contains("\n"));
    }
    @Test void overlongTextIsCut() { assertTrue(UserNotice.build("WARNING", "x".repeat(5000), null, null, 3).body().length() <= 950); }

    @Test void noticesNeverMentionInternalConcepts() {
        for (String e : ALL) {
            String text = (UserNotice.build(e, null, "post", END, 9).title() + " " + UserNotice.build(e, null, "post", END, 9).body()).toLowerCase();
            for (String forbidden : List.of("report", "reporter", "internal", "moderator", "admin ", "investigat", "evidence", "snapshot"))
                assertFalse(text.contains(forbidden), e + " leaks the word '" + forbidden + "': " + text);
        }
    }

    @Test void deliveryBackoffGrowsAndIsCapped() {
        assertEquals(30, UserNotificationDeliverer.backoffSeconds(1)); assertEquals(60, UserNotificationDeliverer.backoffSeconds(2));
        assertEquals(120, UserNotificationDeliverer.backoffSeconds(3)); assertEquals(3600, UserNotificationDeliverer.backoffSeconds(50));
    }
}
