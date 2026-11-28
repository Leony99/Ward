package com.leonycosta.ward.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;

// Encrypts and decrypts sensitive texts stored in the database (a provider's key; the Discord webhook, which works
// like a password: whoever has the URL can post in the channel).
//
// AES-GCM with a 256-bit key. Every encryption uses a new IV (a random 12-byte number). The result is
// ["W1"][12-byte IV][ciphertext + 16-byte tag]. The tag guarantees nobody changed the data: a changed byte makes
// decryption fail instead of returning garbage.
//
// Each value is tied to its place, its context (context(): e.g. "provider-key:<owner>:neon"), given to GCM as
// associated data: someone who can write to the database but has no master key cannot move a stored key to their own
// project, because it only decrypts with the context it was made for. Values stored before the contexts (no "W1")
// still decrypt; ResealCiphertexts rewrites them with their context when Ward starts.
//
// The master key comes from WARD_MASTER_KEY (Secret Manager in production) and is never in the code or the database.
public class Encryptor {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final byte[] MAGIC = {'W', '1'};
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

    // A value's place: its kind and the ids that own it, e.g. context("channel", projectId, "DISCORD")
    public static String context(String kind, UUID owner, String name) {
        return kind + ":" + owner + ":" + name;
    }

    public byte[] encrypt(String text, String context) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(MAGIC.length + iv.length + encrypted.length).put(MAGIC).put(iv).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(byte[] data, String context) {
        if (startsWithMagic(data)) {
            try {
                return open(data, MAGIC.length, context);
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                // a value from before the contexts whose random IV happened to start with "W1": read below
            }
        }
        try {
            return open(data, 0, null);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // the data is not included in the message: it is exactly what we want to protect
            throw new IllegalStateException("Decryption failed: data changed, wrong key or another place", e);
        }
    }

    // Whether the value is in the current format and tied to this context (ResealCiphertexts rewrites the others)
    public boolean sealed(byte[] data, String context) {
        if (!startsWithMagic(data)) {
            return false;
        }
        try {
            open(data, MAGIC.length, context);
            return true;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    private String open(byte[] data, int from, String context) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, data, from, IV_LENGTH));
        if (context != null) {
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        }
        byte[] text = cipher.doFinal(data, from + IV_LENGTH, data.length - from - IV_LENGTH);
        return new String(text, StandardCharsets.UTF_8);
    }

    private static boolean startsWithMagic(byte[] data) {
        return data != null && data.length > MAGIC.length + IV_LENGTH
                && Arrays.equals(data, 0, MAGIC.length, MAGIC, 0, MAGIC.length);
    }
}
