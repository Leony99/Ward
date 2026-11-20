package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;

// The screen must receive the XSRF-TOKEN cookie on a GET to be able to POST (SecurityConfig's csrf.spa()).
//
// A separate context on purpose: Spring Security Test's csrf() permanently replaces the token repository of the
// context it is used in, and then the real cookie is no longer written. No test here uses csrf(), so the path
// under test is the same as the browser's.
@TestPropertySource(properties = "ward.test.context=cookie-xsrf")
class CookieXsrfTest extends IntegrationTest {

    private static RequestPostProcessor signedIn(UUID id) {
        return oauth2Login().attributes(a -> a.put(CurrentUser.ATTRIBUTE, id.toString()));
    }

    private Cookie xsrfCookie(UUID id) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get("/api/me").with(signedIn(id)))
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
    }

    @Test
    void apiGetHandsOutXsrfCookieReadableByTheScreen() throws Exception {
        Cookie xsrf = xsrfCookie(newUser());

        assertThat(xsrf).isNotNull();
        assertThat(xsrf.isHttpOnly()).isFalse();
    }

    @Test
    void postWithXsrfCookieAndHeaderPasses() throws Exception {
        UUID id = newUser();
        Cookie xsrf = xsrfCookie(id);

        ApiResponse r = perform(MockMvcRequestBuilders.post("/api/logout").cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue()).with(signedIn(id)));

        assertThat(r.status()).isEqualTo(204);
    }

    @Test
    void postWithCookieButWithoutHeaderGives403() throws Exception {
        UUID id = newUser();
        Cookie xsrf = xsrfCookie(id);

        ApiResponse r = perform(MockMvcRequestBuilders.post("/api/logout").cookie(xsrf).with(signedIn(id)));

        assertThat(r.status()).isEqualTo(403);
    }
}
