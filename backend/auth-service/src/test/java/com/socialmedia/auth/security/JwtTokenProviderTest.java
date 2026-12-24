package com.socialmedia.auth.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenProviderTest {
    private JwtTokenProvider provider;

    @BeforeEach
    void setUp() {
        provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", "unit-test-only-secret-unit-test-only-secret");
        ReflectionTestUtils.setField(provider, "jwtExpirationMs", 60_000L);
        ReflectionTestUtils.setField(provider, "jwtRefreshExpirationMs", 120_000L);
    }

    @Test
    void onlyRefreshTokensAreRefreshTokens() {
        String refresh = provider.generateRefreshToken(1L, "a@b.c", "sid", 2L);
        assertTrue(provider.isRefreshToken(refresh));
        assertEquals("sid", provider.getSessionIdFromToken(refresh));
        assertEquals(1L, provider.getUserIdFromToken(refresh));
        assertFalse(provider.isRefreshToken(provider.generateAccessToken(1L, "a@b.c", "sid", 2L)));
        assertFalse(provider.isRefreshToken(provider.generateTwoFactorChallengeToken(1L)));
        assertFalse(provider.isRefreshToken(provider.generateWebSessionConfirmToken(1L)));
        assertFalse(provider.isRefreshToken("garbage"));
    }
}
