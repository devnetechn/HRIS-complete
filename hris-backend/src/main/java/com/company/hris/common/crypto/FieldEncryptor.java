package com.company.hris.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Application-level encryption for sensitive columns and files.
 * <ul>
 *   <li>AES-256-GCM with a random 96-bit nonce per value; the output carries a key version so
 *       the key can be rotated later.</li>
 *   <li>A keyed HMAC-SHA256 "blind index" for equality lookups (duplicate detection) without
 *       storing the plaintext.</li>
 * </ul>
 * Both sub-keys are derived from one 256-bit master key supplied via HRIS_DATA_ENCRYPTION_KEY.
 * Losing that key makes the encrypted data unrecoverable, so it must be backed up separately
 * from the database.
 */
@Component
public class FieldEncryptor {

    private static final String TEXT_PREFIX = "v1:";
    private static final byte BINARY_VERSION = 1;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKey encryptionKey;
    private final SecretKey indexKey;

    public FieldEncryptor(@Value("${hris.data-encryption-key:}") String base64MasterKey) {
        byte[] master = decodeMasterKey(base64MasterKey);
        this.encryptionKey = new SecretKeySpec(hmac(master, "hris-field-encryption-v1"), "AES");
        this.indexKey = new SecretKeySpec(hmac(master, "hris-blind-index-v1"), "HmacSHA256");
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        return TEXT_PREFIX + Base64.getEncoder().encodeToString(seal(plaintext.getBytes(StandardCharsets.UTF_8)));
    }

    public String decrypt(String ciphertext) {
        if (ciphertext == null) {
            return null;
        }
        if (!ciphertext.startsWith(TEXT_PREFIX)) {
            throw new IllegalStateException("Unsupported ciphertext version");
        }
        return new String(open(Base64.getDecoder().decode(ciphertext.substring(TEXT_PREFIX.length()))),
                StandardCharsets.UTF_8);
    }

    public byte[] encryptBytes(byte[] plaintext) {
        byte[] sealed = seal(plaintext);
        return ByteBuffer.allocate(1 + sealed.length).put(BINARY_VERSION).put(sealed).array();
    }

    public byte[] decryptBytes(byte[] ciphertext) {
        if (ciphertext.length < 1 + NONCE_BYTES || ciphertext[0] != BINARY_VERSION) {
            throw new IllegalStateException("Unsupported ciphertext version");
        }
        byte[] sealed = new byte[ciphertext.length - 1];
        System.arraycopy(ciphertext, 1, sealed, 0, sealed.length);
        return open(sealed);
    }

    /** Deterministic keyed hash of a normalized value, 64 hex characters. */
    public String blindIndex(String normalizedValue) {
        if (normalizedValue == null) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(indexKey);
            return HexFormat.of().formatHex(mac.doFinal(normalizedValue.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    private byte[] seal(byte[] plaintext) {
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] encrypted = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(NONCE_BYTES + encrypted.length).put(nonce).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    private byte[] open(byte[] sealed) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES));
            return cipher.doFinal(sealed, NONCE_BYTES, sealed.length - NONCE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Decryption failed: wrong key or tampered data", e);
        }
    }

    private static byte[] decodeMasterKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("HRIS_DATA_ENCRYPTION_KEY is not set. Generate a 256-bit key "
                    + "(32 random bytes, Base64) and store it securely; see .env.example.");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("HRIS_DATA_ENCRYPTION_KEY is not valid Base64", e);
        }
        if (key.length != 32) {
            throw new IllegalStateException("HRIS_DATA_ENCRYPTION_KEY must decode to exactly 32 bytes");
        }
        return key;
    }

    private static byte[] hmac(byte[] key, String label) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(label.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
