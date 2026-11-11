package com.socialmedia.admin.actions;

import com.socialmedia.admin.security.AdminPrincipal;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ModerationActionViewTest {
    private static Map<String, Object> row() { Map<String, Object> m = new HashMap<>(); m.put("internalNotes", "secret"); return m; }
    private static AdminPrincipal p(int rank) { return new AdminPrincipal(1L, "n", "R", rank, Set.of(), 1L); }

    @Test void moderatorsDoNotSeeInternalNotes() { Map<String, Object> m = row(); ModerationActionController.redact(m, p(40)); assertNull(m.get("internalNotes")); }
    @Test void seniorReviewersSeeInternalNotes() { Map<String, Object> m = row(); ModerationActionController.redact(m, p(60)); assertEquals("secret", m.get("internalNotes")); }
}
