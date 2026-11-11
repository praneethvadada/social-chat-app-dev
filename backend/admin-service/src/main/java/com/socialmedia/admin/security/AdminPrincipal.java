package com.socialmedia.admin.security;

import java.util.Set;

public record AdminPrincipal(Long id, String name, String role, int rank, Set<String> permissions, Long sessionId) {
    public boolean has(String permission) { return permissions.contains(permission); }
}
