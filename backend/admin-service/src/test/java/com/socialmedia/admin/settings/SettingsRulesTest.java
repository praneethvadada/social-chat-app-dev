package com.socialmedia.admin.settings;

import com.socialmedia.admin.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SettingsRulesTest {
    @Test void unknownKeyIs404() { assertEquals(404, assertThrows(ApiException.class, () -> SettingsService.def("nope")).status().value()); }
    @Test void valueInsideRangePasses() { assertDoesNotThrow(() -> SettingsService.validate(SettingsService.def(SettingsService.APPEAL_WINDOW_DAYS), 14)); }
    @Test void valueBelowMinRejected() { assertThrows(ApiException.class, () -> SettingsService.validate(SettingsService.def(SettingsService.APPEAL_WINDOW_DAYS), 0)); }
    @Test void valueAboveMaxRejected() { assertThrows(ApiException.class, () -> SettingsService.validate(SettingsService.def(SettingsService.APPEAL_MAX_PER_ACTION), 11)); }
    @Test void everyDefaultIsInsideItsOwnRange() {
        SettingsService.DEFS.forEach(d -> assertTrue(d.defaultValue() >= d.min() && d.defaultValue() <= d.max(), d.key()));
    }
}
