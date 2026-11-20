package com.leonycosta.ward.auth;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Fetching the e-mails from GitHub (GET /user/emails) during sign-in. The fake server plays GitHub.
class GithubUserServiceTest {

    private MockWebServer github;

    @BeforeEach
    void start() throws Exception {
        github = new MockWebServer();
        github.start();
    }

    @AfterEach
    void stop() {
        github.close();
    }

    private GithubUserService service(Duration timeout) {
        String baseUrl = github.url("/").toString().replaceAll("/$", "");
        return new GithubUserService(null, RestClient.builder(), baseUrl, timeout);
    }

    @Test
    void fetchesTheEmailsWithTheLoginToken() throws Exception {
        github.enqueue(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("[{\"email\":\"leony@x.com\",\"primary\":true,\"verified\":true}]").build());

        List<Map<String, Object>> emails = service(Duration.ofSeconds(5)).fetchEmails("github-token");

        assertThat(emails).hasSize(1);
        assertThat(github.takeRequest().getHeaders().get("Authorization")).isEqualTo("Bearer github-token");
    }

    @Test
    void githubThatDoesNotAnswerDoesNotHangTheLogin() {
        github.enqueue(new MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).body("[]").build());
        long start = System.nanoTime();

        assertThatThrownBy(() -> service(Duration.ofMillis(300)).fetchEmails("token"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo(GithubUserService.GITHUB_UNAVAILABLE);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }
}
