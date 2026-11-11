package com.socialmedia.admin.security;

import com.socialmedia.admin.config.AdminProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MfaPrimitivesTest {
    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    // RFC 6238 appendix B, SHA-1 vectors (8 digits)
    @Test void matchesRfc6238TestVectors() {
        assertEquals("94287082", Totp.code(RFC_KEY, 59L / 30, 8));
        assertEquals("07081804", Totp.code(RFC_KEY, 1111111109L / 30, 8));
        assertEquals("14050471", Totp.code(RFC_KEY, 1111111111L / 30, 8));
        assertEquals("89005924", Totp.code(RFC_KEY, 1234567890L / 30, 8));
        assertEquals("69279037", Totp.code(RFC_KEY, 2000000000L / 30, 8));
    }
    @Test void sixDigitCodeIsTheLastSixOfTheEightDigitOne() { assertEquals("287082", Totp.code(Totp.base32(RFC_KEY), 59L / 30)); }
    @Test void base32RoundTrips() { assertArrayEquals(RFC_KEY, Totp.unbase32(Totp.base32(RFC_KEY))); assertEquals(32, Totp.newSecret().length()); }

    @Test void acceptsCurrentAndAdjacentStepsOnly() {
        String s = Totp.newSecret(); long now = 1_000_000;
        assertEquals(now, Totp.verify(s, Totp.code(s, now), now, 0));
        assertEquals(now - 1, Totp.verify(s, Totp.code(s, now - 1), now, 0));
        assertEquals(now + 1, Totp.verify(s, Totp.code(s, now + 1), now, 0));
        assertEquals(-1, Totp.verify(s, Totp.code(s, now - 2), now, 0));
        assertEquals(-1, Totp.verify(s, Totp.code(s, now + 2), now, 0));
    }
    @Test void aCodeCannotBeReplayed() {
        String s = Totp.newSecret(); long now = 5_000_000;
        long used = Totp.verify(s, Totp.code(s, now), now, 0);
        assertEquals(-1, Totp.verify(s, Totp.code(s, now), now, used));          // same code again
        assertEquals(-1, Totp.verify(s, Totp.code(s, now - 1), now, used));      // an older one after a newer one
    }
    @Test void rejectsMalformedCodes() {
        String s = Totp.newSecret();
        for (String bad : new String[]{null, "", "12345", "1234567", "abcdef", "12 456", " 123456"}) assertEquals(-1, Totp.verify(s, bad, 1, 0), String.valueOf(bad));
    }
    @Test void otpauthUriIsWellFormed() {
        String u = Totp.otpauthUri("Trust & Safety Admin", "root@test.local", "ABCDEF");
        assertTrue(u.startsWith("otpauth://totp/Trust%20%26%20Safety%20Admin:root%40test.local?secret=ABCDEF&issuer=Trust%20%26%20Safety%20Admin"));
    }

    private static AdminProperties props(String secret) { return new AdminProperties(new AdminProperties.Jwt(secret, 900, 3600), new AdminProperties.Cookie(false), List.of(), new AdminProperties.Bootstrap("", "")); }

    @Test void secretsAreEncryptedAndRoundTrip() {
        MfaCrypto c = new MfaCrypto(props("a-long-admin-jwt-secret-of-at-least-32-bytes"), "");
        String enc = c.encrypt("JBSWY3DPEHPK3PXP");
        assertNotEquals("JBSWY3DPEHPK3PXP", enc); assertFalse(enc.contains("JBSWY3"));
        assertEquals("JBSWY3DPEHPK3PXP", c.decrypt(enc));
        assertNotEquals(enc, c.encrypt("JBSWY3DPEHPK3PXP")); // fresh IV every time
    }
    @Test void tamperedOrForeignCiphertextIsRejected() {
        MfaCrypto a = new MfaCrypto(props("a-long-admin-jwt-secret-of-at-least-32-bytes"), "key-one");
        MfaCrypto b = new MfaCrypto(props("a-long-admin-jwt-secret-of-at-least-32-bytes"), "key-two");
        String enc = a.encrypt("SECRET");
        assertThrows(IllegalStateException.class, () -> b.decrypt(enc));
        char[] ch = enc.toCharArray(); ch[20] = ch[20] == 'A' ? 'B' : 'A'; // a real data character, not base64 padding bits
        assertThrows(IllegalStateException.class, () -> a.decrypt(new String(ch)));
    }
    @Test void aChallengeTokenIsNeverAnAccessToken() {
        JwtService jwt = new JwtService(props("a-long-admin-jwt-secret-of-at-least-32-bytes"));
        String challenge = jwt.issueChallenge(7L), access = jwt.issue(7L, 99L);
        assertTrue(jwt.parse(challenge).isEmpty());                    // cannot authenticate any request
        assertEquals(7L, jwt.parseChallenge(challenge).orElseThrow());
        assertTrue(jwt.parseChallenge(access).isEmpty());              // and an access token cannot be used to skip the second step
        assertEquals(7L, jwt.parse(access).orElseThrow()[0]);
    }
}
