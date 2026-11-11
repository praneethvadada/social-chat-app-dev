package com.socialmedia.gateway.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockInternalPathsFilterTest {
    @Test void blocksDirectInternalPaths() {
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/internal/admin/users"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/social/internal/admin/posts/1"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/admin/internal/appeals"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/internal"));
    }
    @Test void blocksEncodedAndOddlyWrittenVariants() {
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/%69nternal/admin/users"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/%2569nternal/admin/users")); // double-encoded
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/INTERNAL/admin/users"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth//internal/admin"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/x/..%2Finternal/admin"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/internal;x=1/admin"));
        assertTrue(BlockInternalPathsFilter.isInternal("/api/auth/%zz/internal"));
    }
    @Test void allowsNormalTraffic() {
        assertFalse(BlockInternalPathsFilter.isInternal("/api/auth/login"));
        assertFalse(BlockInternalPathsFilter.isInternal("/api/auth/appeals"));
        assertFalse(BlockInternalPathsFilter.isInternal("/api/admin/appeals/5"));
        assertFalse(BlockInternalPathsFilter.isInternal("/api/social/posts/1"));
        assertFalse(BlockInternalPathsFilter.isInternal("/api/social/posts/internalization"));
        assertFalse(BlockInternalPathsFilter.isInternal("/api/auth/search?x=internal".split("\\?")[0]));
        assertFalse(BlockInternalPathsFilter.isInternal(null));
    }
}
