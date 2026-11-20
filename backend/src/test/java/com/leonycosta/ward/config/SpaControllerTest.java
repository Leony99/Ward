package com.leonycosta.ward.config;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// The screens (the frontend build) live in static/ inside the jar. React routes (/, /sign-in) are not files, so
// Spring must return index.html for them; React decides what to show.
// In the tests, the fake index.html is in src/test/resources/static.
class SpaControllerTest extends IntegrationTest {

    private String servedPage(String path) throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.get(path)).andReturn();
        // forward: MockMvc does not run the forward, it only says where it would go
        return r.getResponse().getForwardedUrl() != null
                ? r.getResponse().getForwardedUrl()
                : r.getResponse().getContentAsString();
    }

    @Test
    void rootReturnsTheIndex() throws Exception {
        assertThat(servedPage("/")).contains("index.html");
    }

    @Test
    void signInReturnsTheIndex() throws Exception {
        assertThat(servedPage("/sign-in")).isEqualTo("/index.html");
    }

    @Test
    void anotherFrontRouteReturnsTheIndex() throws Exception {
        assertThat(servedPage("/any-screen")).isEqualTo("/index.html");
    }

    @Test
    void missingFileGives404() throws Exception {
        int status = mvc.perform(MockMvcRequestBuilders.get("/assets/does-not-exist.js")).andReturn().getResponse().getStatus();

        assertThat(status).isEqualTo(404);
    }

    @Test
    void unknownApiNeverReturnsTheIndex() {
        // without login: 401 in JSON
        ApiResponse noLogin = get("/api/does-not-exist", null);
        assertThat(noLogin.status()).isEqualTo(401);
        assertThat(noLogin.body()).doesNotContain("test-screen");

        // with login: 404, not the screen
        UUID user = newUser();
        ApiResponse withLogin = get("/api/does-not-exist", asUser(user));
        assertThat(withLogin.status()).isEqualTo(404);
        assertThat(withLogin.body()).doesNotContain("test-screen");
    }

    @Test
    void springRoutesDoNotBecomeScreens() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.get("/internal/check")).andReturn();

        assertThat(r.getResponse().getForwardedUrl()).isNull();
    }
}
