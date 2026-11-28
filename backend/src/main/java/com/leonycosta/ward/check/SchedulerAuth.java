package com.leonycosta.ward.check;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

// Who may call POST /internal/check (the tick).
//
//   production: Cloud Scheduler sends a Google ID token (OIDC) for its own service account (WARD_SCHEDULER_ACCOUNT),
//               made for Ward's address (WARD_SCHEDULER_AUDIENCE). Ward checks Google's signature (its public keys),
//               the issuer, the audience, the expiry and the account. No key sits in plain text in the job's settings,
//               where anyone who can read the project could copy it; the internal key is then refused.
//   otherwise:  (local, tests) the internal key in X-Ward-Key, at least 32 characters, compared in constant time
//               (MessageDigest.isEqual: a plain equals() stops at the first different character, and timing it would
//               help guess the key).
@Component
public class SchedulerAuth {

    static final int SHORTEST_KEY = 32;
    private static final Set<String> GOOGLE = Set.of("https://accounts.google.com", "accounts.google.com");

    private final byte[] key;
    private final JwtDecoder tokens;

    public SchedulerAuth(@Value("${ward.internal-key}") String key,
                         @Value("${ward.scheduler.account:}") String account,
                         @Value("${ward.scheduler.audience:}") String audience,
                         @Value("${ward.scheduler.certs-url:https://www.googleapis.com/oauth2/v3/certs}") String certs) {
        if (key == null || key.length() < SHORTEST_KEY) {
            throw new IllegalStateException("Set WARD_INTERNAL_KEY, with at least " + SHORTEST_KEY + " characters");
        }
        this.key = key.getBytes(StandardCharsets.UTF_8);
        if (account == null || account.isBlank()) {
            this.tokens = null;
            return;
        }
        if (audience == null || audience.isBlank()) {
            throw new IllegalStateException("Set WARD_SCHEDULER_AUDIENCE (Ward's /internal/check address) with WARD_SCHEDULER_ACCOUNT");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(certs).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(),
                claim(jwt -> GOOGLE.contains(String.valueOf(jwt.getClaimAsString("iss")))),
                claim(jwt -> jwt.getAudience() != null && jwt.getAudience().contains(audience)),
                claim(jwt -> account.equalsIgnoreCase(jwt.getClaimAsString("email"))
                        && Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")))));
        this.tokens = decoder;
    }

    // keyHeader: X-Ward-Key; authorization: the Authorization header ("Bearer <token>")
    public boolean allowed(String keyHeader, String authorization) {
        if (tokens == null) {
            return keyHeader != null && MessageDigest.isEqual(key, keyHeader.getBytes(StandardCharsets.UTF_8));
        }
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return false;
        }
        try {
            tokens.decode(authorization.substring("Bearer ".length()).strip());
            return true;
        } catch (JwtException e) {
            return false;
        }
    }

    private static OAuth2TokenValidator<Jwt> claim(java.util.function.Predicate<Jwt> test) {
        return jwt -> test.test(jwt)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    }
}
