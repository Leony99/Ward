package com.leonycosta.ward.crypto;

import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Alert targets and provider keys are stored encrypted in the database, each tied to its place (its context): a value
// copied to another project or owner does not decrypt there.
class EncryptorTest {

    private static final byte[] KEY = "a-32-byte-key-only-for-the-tests".getBytes(StandardCharsets.UTF_8);
    private static final String HERE = Encryptor.context("provider-key", UUID.randomUUID(), "neon");

    @Test
    void roundTrip() {
        Encryptor encryptor = new Encryptor(KEY);

        byte[] encrypted = encryptor.encrypt("https://discord.com/api/webhooks/123/abc", HERE);

        assertThat(encryptor.decrypt(encrypted, HERE)).isEqualTo("https://discord.com/api/webhooks/123/abc");
        assertThat(new String(encrypted, StandardCharsets.ISO_8859_1)).doesNotContain("discord");
        assertThat(encryptor.sealed(encrypted, HERE)).isTrue();
    }

    @Test
    void twoEncryptionsOfTheSameTextDiffer() {
        Encryptor encryptor = new Encryptor(KEY);

        assertThat(encryptor.encrypt("same text", HERE)).isNotEqualTo(encryptor.encrypt("same text", HERE));
    }

    // someone who can write to the database, but has no master key, moves a key to their own project: it fails
    @Test
    void aValueMovedToAnotherPlaceDoesNotDecrypt() {
        Encryptor encryptor = new Encryptor(KEY);
        byte[] encrypted = encryptor.encrypt("secret", HERE);
        String elsewhere = Encryptor.context("provider-key", UUID.randomUUID(), "neon");

        assertThatThrownBy(() -> encryptor.decrypt(encrypted, elsewhere)).isInstanceOf(IllegalStateException.class);
        assertThat(encryptor.sealed(encrypted, elsewhere)).isFalse();
    }

    // values stored before the contexts still decrypt (and are not "sealed": ResealCiphertexts rewrites them)
    @Test
    void aValueStoredBeforeTheContextsStillDecrypts() throws Exception {
        Encryptor encryptor = new Encryptor(KEY);
        byte[] legacy = legacy("old secret");

        assertThat(encryptor.decrypt(legacy, HERE)).isEqualTo("old secret");
        assertThat(encryptor.sealed(legacy, HERE)).isFalse();
    }

    @Test
    void tamperedDataFails() {
        Encryptor encryptor = new Encryptor(KEY);
        byte[] encrypted = encryptor.encrypt("secret", HERE);
        encrypted[encrypted.length - 1] ^= 1;

        assertThatThrownBy(() -> encryptor.decrypt(encrypted, HERE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anotherKeyDoesNotDecrypt() {
        byte[] encrypted = new Encryptor(KEY).encrypt("secret", HERE);
        Encryptor other = new Encryptor("another-32-byte-key-for-the-test".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> other.decrypt(encrypted, HERE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrongKeySizeFails() {
        assertThatThrownBy(() -> new Encryptor(new byte[16])).isInstanceOf(IllegalArgumentException.class);
    }

    // the format before contexts: [12-byte IV][ciphertext + tag], no associated data
    private static byte[] legacy(String text) throws Exception {
        byte[] iv = new byte[12];
        new java.security.SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "AES"), new GCMParameterSpec(128, iv));
        byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
    }
}
