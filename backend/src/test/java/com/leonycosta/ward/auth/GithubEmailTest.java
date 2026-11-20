package com.leonycosta.ward.auth;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// GitHub returns several e-mails of the account (GET /user/emails). Ward uses the primary one, and only if verified.
class GithubEmailTest {

    @Test
    void usesThePrimaryVerifiedEmail() {
        List<Map<String, Object>> emails = List.of(
                Map.of("email", "other@x.com", "primary", false, "verified", true),
                Map.of("email", "primary@x.com", "primary", true, "verified", true));

        assertThat(GithubUserService.primaryVerifiedEmail(emails)).contains("primary@x.com");
    }

    @Test
    void unverifiedPrimaryIsNotEnough() {
        List<Map<String, Object>> emails = List.of(
                Map.of("email", "other@x.com", "primary", false, "verified", true),
                Map.of("email", "primary@x.com", "primary", true, "verified", false));

        assertThat(GithubUserService.primaryVerifiedEmail(emails)).isEmpty();
    }

    @Test
    void emptyListHasNoEmail() {
        assertThat(GithubUserService.primaryVerifiedEmail(List.of())).isEmpty();
    }
}
