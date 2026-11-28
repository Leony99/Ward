package com.leonycosta.ward.auth;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.leonycosta.ward.user.Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// GitHub sign-in: the profile (GET /user) and the e-mails (GET /user/emails). The fake server plays GitHub.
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

    // The whole sign-in, as GitHub answers it: the id comes as a number (e.g. 1234567), not as text
    @Test
    void signInWithANumericGithubIdCreatesTheUser() {
        github.enqueue(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("{\"id\":1234567,\"login\":\"Leony99\",\"name\":\"Leony\",\"avatar_url\":\"https://avatar/l\"}").build());
        github.enqueue(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("[{\"email\":\"leony@x.com\",\"primary\":true,\"verified\":true}]").build());
        ExternalLoginService login = mock(ExternalLoginService.class);
        UUID wardId = UUID.randomUUID();
        when(login.signIn(any(), anyString(), anyString(), anyBoolean(), any(), any())).thenReturn(wardId);
        String baseUrl = github.url("/").toString().replaceAll("/$", "");
        GithubUserService service = new GithubUserService(login, RestClient.builder(), baseUrl, Duration.ofSeconds(5));

        OAuth2User user = service.loadUser(request(baseUrl + "/user"));

        verify(login).signIn(eq(Provider.GITHUB), eq("1234567"), eq("leony@x.com"), eq(true), eq("Leony"),
                eq("https://avatar/l"));
        assertThat(user.<String>getAttribute(CurrentUser.ATTRIBUTE)).isEqualTo(wardId.toString());
        // the session is indexed by the Ward user (one person, whatever provider), so "sign out everywhere" finds all
        assertThat(user.getName()).isEqualTo(wardId.toString());
    }

    // A bug or the database down during sign-in becomes a normal sign-in failure: the screen shows "could not
    // sign in" instead of Spring's error page
    @Test
    void unexpectedErrorBecomesALoginFailure() {
        github.enqueue(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("{\"id\":1234567,\"login\":\"Leony99\"}").build());
        github.enqueue(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("[{\"email\":\"leony@x.com\",\"primary\":true,\"verified\":true}]").build());
        ExternalLoginService login = mock(ExternalLoginService.class);
        when(login.signIn(any(), anyString(), anyString(), anyBoolean(), any(), any()))
                .thenThrow(new IllegalStateException("database down"));
        String baseUrl = github.url("/").toString().replaceAll("/$", "");
        GithubUserService service = new GithubUserService(login, RestClient.builder(), baseUrl, Duration.ofSeconds(5));

        assertThatThrownBy(() -> service.loadUser(request(baseUrl + "/user")))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo(LoginFailureHandler.LOGIN_FAILED);
    }

    private static OAuth2UserRequest request(String userInfoUri) {
        ClientRegistration github = ClientRegistration.withRegistrationId("github")
                .clientId("id").clientSecret("secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/login/oauth2/code/github")
                .authorizationUri("https://github.test/authorize").tokenUri("https://github.test/token")
                .userInfoUri(userInfoUri).userNameAttributeName("id")
                .build();
        OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "github-token",
                Instant.now(), Instant.now().plusSeconds(60));
        return new OAuth2UserRequest(github, token);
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
