package com.company.hris.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

import com.company.hris.common.crypto.FieldEncryptor;

class FieldEncryptorTest {

    private static final String KEY_A = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String KEY_B = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());

    private final FieldEncryptor encryptor = new FieldEncryptor(KEY_A);

    @Test
    void textRoundTripsAndUsesFreshNonce() {
        String first = encryptor.encrypt("3412345678");
        String second = encryptor.encrypt("3412345678");
        assertThat(first).startsWith("v1:").isNotEqualTo(second).doesNotContain("3412345678");
        assertThat(encryptor.decrypt(first)).isEqualTo("3412345678");
        assertThat(encryptor.encrypt(null)).isNull();
        assertThat(encryptor.decrypt(null)).isNull();
    }

    @Test
    void bytesRoundTrip() {
        byte[] plain = "%PDF-1.7 contract".getBytes(StandardCharsets.US_ASCII);
        byte[] sealed = encryptor.encryptBytes(plain);
        assertThat(sealed).isNotEqualTo(plain);
        assertThat(encryptor.decryptBytes(sealed)).isEqualTo(plain);
    }

    @Test
    void tamperingAndWrongKeyAreDetected() {
        byte[] sealed = encryptor.encryptBytes("payload".getBytes());
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> encryptor.decryptBytes(sealed)).isInstanceOf(IllegalStateException.class);

        String text = encryptor.encrypt("123456789");
        assertThatThrownBy(() -> new FieldEncryptor(KEY_B).decrypt(text)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void blindIndexIsDeterministicAndKeyed() {
        assertThat(encryptor.blindIndex("SSS:3412345678")).hasSize(64)
                .isEqualTo(encryptor.blindIndex("SSS:3412345678"))
                .isNotEqualTo(encryptor.blindIndex("SSS:3412345679"))
                .isNotEqualTo(new FieldEncryptor(KEY_B).blindIndex("SSS:3412345678"));
    }

    @Test
    void missingOrWrongSizedKeyIsRejectedAtStartup() {
        assertThatThrownBy(() -> new FieldEncryptor("")).hasMessageContaining("HRIS_DATA_ENCRYPTION_KEY");
        assertThatThrownBy(() -> new FieldEncryptor(Base64.getEncoder().encodeToString(new byte[16])))
                .hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> new FieldEncryptor("not base64!")).hasMessageContaining("Base64");
    }
}
