package com.leonycosta.ward.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Alert targets (e.g. the Discord webhook, which works like a password) are stored encrypted in the database.
class EncryptorTest {

    private static final byte[] KEY = "a-32-byte-key-only-for-the-tests".getBytes(StandardCharsets.UTF_8);

    @Test
    void roundTrip() {
        Encryptor encryptor = new Encryptor(KEY);

        byte[] encrypted = encryptor.encrypt("https://discord.com/api/webhooks/123/abc");

        assertThat(encryptor.decrypt(encrypted)).isEqualTo("https://discord.com/api/webhooks/123/abc");
        assertThat(new String(encrypted, StandardCharsets.ISO_8859_1)).doesNotContain("discord");
    }

    @Test
    void twoEncryptionsOfTheSameTextDiffer() {
        Encryptor encryptor = new Encryptor(KEY);

        assertThat(encryptor.encrypt("same text")).isNotEqualTo(encryptor.encrypt("same text"));
    }

    @Test
    void tamperedDataFails() {
        Encryptor encryptor = new Encryptor(KEY);
        byte[] encrypted = encryptor.encrypt("secret");
        encrypted[encrypted.length - 1] ^= 1;

        assertThatThrownBy(() -> encryptor.decrypt(encrypted)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anotherKeyDoesNotDecrypt() {
        byte[] encrypted = new Encryptor(KEY).encrypt("secret");
        Encryptor other = new Encryptor("another-32-byte-key-for-the-test".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> other.decrypt(encrypted)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrongKeySizeFails() {
        assertThatThrownBy(() -> new Encryptor(new byte[16])).isInstanceOf(IllegalArgumentException.class);
    }
}
