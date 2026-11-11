package com.socialmedia.admin.dashboard;

import com.socialmedia.admin.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnalyticsRangeTest {
    @Test void defaultsToThirtyDays() { assertEquals(30, AnalyticsService.range(null, null).days()); }
    @Test void singleDayIsInclusive() { assertEquals(1, AnalyticsService.range("2026-11-09", "2026-11-09").days()); }
    @Test void fromAfterToRejected() { assertEquals(400, assertThrows(ApiException.class, () -> AnalyticsService.range("2026-11-10", "2026-11-09")).status().value()); }
    @Test void tooLongRejected() { assertThrows(ApiException.class, () -> AnalyticsService.range("2025-01-01", "2026-11-09")); }
    @Test void exactlyMaxAllowed() { assertDoesNotThrow(() -> AnalyticsService.range("2025-11-09", "2026-11-09")); }
    @Test void garbageRejected() { assertThrows(ApiException.class, () -> AnalyticsService.range("yesterday", "today")); }
}
