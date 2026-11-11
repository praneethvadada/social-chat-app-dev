package com.socialmedia.admin.policies;

import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.security.AdminPrincipal;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PolicyRulesTest {
    private static final String BODY = "Users must not harass other people on the platform.";
    private static PolicyService.Draft d(String title, String action, String sev, String body) { return new PolicyService.Draft(title, "Safety", "Summary", body, action, sev, "note"); }
    private static AdminPrincipal p(long id, int rank) { return new AdminPrincipal(id, "n", "R", rank, Set.of(), 1L); }

    @Test void validDraftPasses() { assertDoesNotThrow(() -> PolicyService.validate(d("Harassment", "WARN", "MEDIUM", BODY))); }
    @Test void unknownActionRejected() { assertThrows(ApiException.class, () -> PolicyService.validate(d("Harassment", "DELETE_USER", "MEDIUM", BODY))); }
    @Test void unknownSeverityRejected() { assertThrows(ApiException.class, () -> PolicyService.validate(d("Harassment", "WARN", "EXTREME", BODY))); }
    @Test void shortBodyRejected() { assertThrows(ApiException.class, () -> PolicyService.validate(d("Harassment", "WARN", "LOW", "too short"))); }
    @Test void authorCannotApproveOwnRevision() { assertEquals(403, assertThrows(ApiException.class, () -> PolicyService.checkNotAuthor(7L, p(7, 80))).status().value()); }
    @Test void otherAdminCanApprove() { assertDoesNotThrow(() -> PolicyService.checkNotAuthor(7L, p(8, 80))); }
    @Test void superAdminMayOverride() { assertDoesNotThrow(() -> PolicyService.checkNotAuthor(7L, p(7, 100))); }
}
