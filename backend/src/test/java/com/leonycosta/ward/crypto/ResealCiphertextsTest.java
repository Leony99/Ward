package com.leonycosta.ward.crypto;

import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// A key stored before the contexts (see Encryptor) is tied to its place when Ward starts, and still reads the same.
class ResealCiphertextsTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Encryptor encryptor;

    @Autowired
    ResealCiphertexts reseal;

    @Value("${ward.master-key}")
    String masterKey;

    @Test
    void aKeyStoredTheOldWayIsTiedToItsPlace() throws Exception {
        UUID user = newUser();
        String project = post("/api/projects", body("schedule", defaultSchedule(), "name", "P", "description", null,
                "providers", List.of(Map.of("provider", "fake-key", "credentials", "good"))), asUser(user))
                .expect(201).str("$.id");
        jdbc.update("UPDATE project_provider SET credentials = ? WHERE project_id = ?::uuid", legacy("good"), project);

        reseal.run(null);

        byte[] stored = jdbc.queryForObject("SELECT credentials FROM project_provider WHERE project_id = ?::uuid",
                byte[].class, project);
        String here = Contexts.providerKey(user, "fake-key");
        assertThat(encryptor.sealed(stored, here)).isTrue();
        assertThat(encryptor.decrypt(stored, here)).isEqualTo("good");
    }

    // the format before contexts, with the same master key
    private byte[] legacy(String text) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Base64.getDecoder().decode(masterKey.trim()), "AES"),
                new GCMParameterSpec(128, iv));
        byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
    }
}
