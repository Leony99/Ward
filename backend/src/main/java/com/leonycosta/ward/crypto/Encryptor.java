package com.leonycosta.ward.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

// Encrypts and decrypts sensitive texts stored in the database (e.g. the Discord webhook, which works like a password:
// whoever has the URL can post in the channel).
//
// AES-GCM with a 256-bit key. Every encryption uses a new IV (a random 12-byte number), stored at the start of the
// result: [12-byte IV][ciphertext + 16-byte tag]. The tag guarantees nobody changed the data: a changed byte makes
// decryption fail instead of returning garbage.
//
// The master key comes from WARD_MASTER_KEY (Secret Manager in production) and is never in the code or the database.
public class Encryptor {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public Encryptor(byte[] key) {
        if (key == null || key.length != 32) {
            throw new IllegalArgumentException("The master key must have 32 bytes (256 bits)");
        }
        this.key = new SecretKeySpec(key, "AES");
    }

    public byte[] encrypt(String text) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, data, 0, IV_LENGTH));
            byte[] text = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
            return new String(text, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // the data is not included in the message: it is exactly what we want to protect
            throw new IllegalStateException("Decryption failed: data changed or wrong key", e);
        }
    }
}
