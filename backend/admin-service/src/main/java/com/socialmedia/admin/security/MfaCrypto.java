package com.socialmedia.admin.security;

import com.socialmedia.admin.config.AdminProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts TOTP secrets at rest so a database leak alone cannot generate admin codes. Key: ADMIN_MFA_KEY if set (recommended,
 * lets you rotate the JWT secret without breaking MFA); otherwise derived from the admin JWT secret.
 */
@Component
public class MfaCrypto {
    private final SecretKeySpec key;
    private final SecureRandom rng = new SecureRandom();

    public MfaCrypto(AdminProperties props, @Value("${admin.mfa.key:}") String mfaKey) {
        String material = mfaKey != null && !mfaKey.isBlank() ? "mfa-key-v1:" + mfaKey : "mfa-derived-v1:" + props.jwt().secret();
        try { this.key = new SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8)), "AES"); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[12]; rng.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (Exception e) { throw new IllegalStateException("encrypt failed", e); }
    }

    public String decrypt(String stored) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) { throw new IllegalStateException("MFA secret cannot be decrypted (was ADMIN_MFA_KEY or the JWT secret changed?)", e); }
    }
}
