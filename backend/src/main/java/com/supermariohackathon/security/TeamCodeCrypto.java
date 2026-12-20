package com.supermariohackathon.security;

import com.supermariohackathon.config.SecurityProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class TeamCodeCrypto {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final byte[] pepper;
    private final SecretKeySpec encryptionKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public TeamCodeCrypto(SecurityProperties properties) {
        if (properties.teamCodePepper() == null || properties.teamCodePepper().isBlank()) {
            throw new IllegalStateException("TEAM_CODE_PEPPER must be configured");
        }
        if (properties.teamCodeEncryptionKey() == null || properties.teamCodeEncryptionKey().isBlank()) {
            throw new IllegalStateException("TEAM_CODE_ENCRYPTION_KEY must be configured");
        }

        this.pepper = properties.teamCodePepper().getBytes(StandardCharsets.UTF_8);
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(properties.teamCodeEncryptionKey());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("TEAM_CODE_ENCRYPTION_KEY must be valid Base64", exception);
        }
        if (keyBytes.length != 32) {
            throw new IllegalStateException("TEAM_CODE_ENCRYPTION_KEY must decode to exactly 32 bytes");
        }
        this.encryptionKey = new SecretKeySpec(keyBytes, "AES");
    }

    public String hash(String code) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(pepper, HMAC_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(code.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to hash verification code", exception);
        }
    }

    public byte[] encrypt(String code) {
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(code.getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
            return payload;
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt verification code", exception);
        }
    }

    public String decrypt(byte[] payload) {
        if (payload == null || payload.length <= GCM_IV_BYTES) {
            throw new IllegalStateException("Invalid encrypted verification code payload");
        }
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            System.arraycopy(payload, 0, iv, 0, GCM_IV_BYTES);
            byte[] encrypted = new byte[payload.length - GCM_IV_BYTES];
            System.arraycopy(payload, GCM_IV_BYTES, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to decrypt verification code", exception);
        }
    }
}
