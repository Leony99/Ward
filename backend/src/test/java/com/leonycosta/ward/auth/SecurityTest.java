package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;

// Access rules: the API requires login, CSRF protects writes, and health and the sign-in screen are public.
class SecurityTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void apiWithoutLoginGives401JsonAndDoesNotRedirect() {
        ApiResponse r = get("/api/me", null).expect(401);

        assertThat(r.str("$.status")).isEqualTo("401");
        assertThat(r.str("$.title")).isEqualTo("Unauthorized");
    }

    @Test
    void response401DeclaresUtf8() throws Exception {
        // without a declared charset, the real Tomcat sends non-ASCII characters in ISO-8859-1
        var response = mvc.perform(MockMvcRequestBuilders.get("/api/me")).andReturn().getResponse();

        assertThat(response.getCharacterEncoding()).isEqualToIgnoringCase("UTF-8");
        assertThat(response.getContentType()).containsIgnoringCase("charset=UTF-8");
    }

    @Test
    void meWithLoginReturnsData() {
        UUID id = newUser();

        ApiResponse r = get("/api/me", asUser(id)).expect(200);

        assertThat(r.str("$.id")).isEqualTo(id.toString());
        assertThat(r.str("$.email")).endsWith("@test.com");
        assertThat(r.str("$.name")).isEqualTo("Test User");
    }

    @Test
    void sessionOfAUserThatNoLongerExistsGives401() {
        // the session is still alive, but the user was deleted from the database: the screen must go back to
        // sign-in, not get a 500
        ApiResponse r = get("/api/me", asUser(UUID.randomUUID()));

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    void postWithoutCsrfGives403() {
        UUID id = newUser();

        ApiResponse r = perform(MockMvcRequestBuilders.post("/api/logout")
                .with(oauth2Login().attributes(a -> a.put(CurrentUser.ATTRIBUTE, id.toString()))));

        assertThat(r.status()).isEqualTo(403);
    }

    @Test
    void livenessWithoutLogin() {
        get("/actuator/health/liveness", null).expect(200);
    }

    @Test
    void signInPageDoesNotRequireLogin() {
        assertThat(get("/sign-in", null).status()).isNotIn(401, 302);
    }

    @Test
    void loginStartRedirectsToGithub() {
        ApiResponse r = perform(MockMvcRequestBuilders.get("/oauth2/authorization/github"));

        assertThat(r.status()).isEqualTo(302);
    }

    @Test
    void logoutDeletesTheSessionFromTheDatabase() throws Exception {
        UUID id = newUser();
        // starting the login stores the GitHub request in the session: that creates a real session in PostgreSQL
        Cookie cookie = mvc.perform(MockMvcRequestBuilders.get("/oauth2/authorization/github"))
                .andReturn().getResponse().getCookie("SESSION");
        assertThat(cookie).isNotNull();
        String sessionId = new String(Base64.getDecoder().decode(cookie.getValue()));
        assertThat(sessionsWithId(sessionId)).isEqualTo(1);

        ApiResponse r = perform(MockMvcRequestBuilders.post("/api/logout").cookie(cookie).with(asUser(id)));

        assertThat(r.status()).isEqualTo(204);
        assertThat(sessionsWithId(sessionId)).isZero();
    }

    private int sessionsWithId(String sessionId) {
        return jdbc.queryForObject("select count(*) from spring_session where session_id = ?", Integer.class, sessionId);
    }
}
