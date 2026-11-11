package com.socialmedia.admin.search;

import com.socialmedia.admin.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SearchRulesTest {
    @Test void trimsInput() { assertEquals("dave", SearchService.normalise("  dave ")); }
    @Test void tooShortRejected() { assertEquals(400, assertThrows(ApiException.class, () -> SearchService.normalise("a")).status().value()); }
    @Test void singleDigitIdIsAllowed() { assertEquals("9", SearchService.normalise("9")); assertThrows(ApiException.class, () -> SearchService.normalise("x")); }
    @Test void blankAndNullRejected() { assertThrows(ApiException.class, () -> SearchService.normalise("   ")); assertThrows(ApiException.class, () -> SearchService.normalise(null)); }
    @Test void tooLongRejected() { assertThrows(ApiException.class, () -> SearchService.normalise("x".repeat(101))); }
    @Test void numericQueriesAreIds() { assertEquals(104L, SearchService.idOf("104")); assertEquals(55L, SearchService.idOf("#55")); }
    @Test void textAndEmailsAreNotIds() { assertNull(SearchService.idOf("dave")); assertNull(SearchService.idOf("a@b.com")); assertNull(SearchService.idOf("12abc")); }
    @Test void reportNumbersRecognised() {
        assertTrue(SearchService.REPORT_NO.matcher("RPT-000042").matches()); assertTrue(SearchService.REPORT_NO.matcher("crp-7").matches());
        assertFalse(SearchService.REPORT_NO.matcher("RPT 42").matches());
    }
}
