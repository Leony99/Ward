package com.leonycosta.ward.check;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Who may call POST /internal/check. In production, Cloud Scheduler sends a Google ID token (OIDC) for its own service
// account, so no key sits in plain text in the job's settings; without that set up (local, tests), the internal key.
class SchedulerAuthTest {

    private static final String KEY = "k".repeat(32);
    private static final String ACCOUNT = "ward-scheduler@ward-prod.iam.gserviceaccount.com";
    private static final String AUDIENCE = "https://ward-1.us-central1.run.app/internal/check";

    private MockWebServer google;
    private RSAKey signing;
    private SchedulerAuth auth;

    @BeforeEach
    void start() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        signing = new RSAKey.Builder((RSAPublicKey) pair.getPublic()).privateKey((RSAPrivateKey) pair.getPrivate())
                .keyID("k1").build();
        google = new MockWebServer();
        google.start();
        for (int i = 0; i < 5; i++) {
            google.enqueue(new MockResponse.Builder().addHeader("Content-Type", "application/json")
                    .body(new JWKSet(signing.toPublicJWK()).toString()).build());
        }
        auth = new SchedulerAuth(KEY, ACCOUNT, AUDIENCE, google.url("/certs").toString());
    }

    @AfterEach
    void stop() {
        google.close();
    }

    private String token(String issuer, String audience, String email, boolean verified, Instant expires) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject("1")
                .claim("email", email).claim("email_verified", verified)
                .issueTime(Date.from(Instant.now().minusSeconds(10))).expirationTime(Date.from(expires)).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), claims);
        jwt.sign(new RSASSASigner(signing));
        return "Bearer " + jwt.serialize();
    }

    private String good() throws Exception {
        return token("https://accounts.google.com", AUDIENCE, ACCOUNT, true, Instant.now().plusSeconds(300));
    }

    @Test
    void googlesTokenForTheSchedulersAccountIsAccepted() throws Exception {
        assertThat(auth.allowed(null, good())).isTrue();
    }

    @Test
    void theKeyNoLongerOpensItOnceTheSchedulerSendsTokens() {
        assertThat(auth.allowed(KEY, null)).isFalse();
    }

    @Test
    void aTokenForAnotherAccountAudienceOrIssuerOrAnExpiredOneIsRefused() throws Exception {
        Instant later = Instant.now().plusSeconds(300);
        assertThat(auth.allowed(null, token("https://accounts.google.com", AUDIENCE, "someone@else.com", true, later))).isFalse();
        assertThat(auth.allowed(null, token("https://accounts.google.com", "https://other.app", ACCOUNT, true, later))).isFalse();
        assertThat(auth.allowed(null, token("https://evil.example.com", AUDIENCE, ACCOUNT, true, later))).isFalse();
        assertThat(auth.allowed(null, token("https://accounts.google.com", AUDIENCE, ACCOUNT, false, later))).isFalse();
        assertThat(auth.allowed(null, token("https://accounts.google.com", AUDIENCE, ACCOUNT, true,
                Instant.now().minusSeconds(600)))).isFalse();
    }

    @Test
    void aTokenSignedByAnotherKeyIsRefused() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair other = generator.generateKeyPair();
        signing = new RSAKey.Builder((RSAPublicKey) other.getPublic()).privateKey((RSAPrivateKey) other.getPrivate())
                .keyID("k1").build();

        assertThat(auth.allowed(null, good())).isFalse();
    }

    @Test
    void withoutTheSchedulersAccountTheKeyIsUsed() {
        SchedulerAuth byKey = new SchedulerAuth(KEY, "", "", "unused");

        assertThat(byKey.allowed(KEY, null)).isTrue();
        assertThat(byKey.allowed("k".repeat(31) + "x", null)).isFalse();
        assertThat(byKey.allowed(null, null)).isFalse();
    }

    @Test
    void aShortKeyStopsWardFromStarting() {
        assertThatThrownBy(() -> new SchedulerAuth("short", "", "", "unused"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32");
    }

    @Test
    void anAccountWithoutAnAudienceStopsWardFromStarting() {
        assertThatThrownBy(() -> new SchedulerAuth(KEY, ACCOUNT, "", "unused"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("WARD_SCHEDULER_AUDIENCE");
    }
}
