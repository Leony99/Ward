package com.leonycosta.ward.check;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;

// POST /internal/check: Cloud Scheduler calls it every 5 minutes (a tick), with the key in the X-Ward-Key header.
// No login or CSRF (the caller is a robot), so the key is the only protection.
class CheckControllerTest extends IntegrationTest {

    @Test
    void withoutKeyGives401() {
        ApiResponse r = perform(MockMvcRequestBuilders.post("/internal/check"));

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    void wrongKeyGives401() {
        ApiResponse r = perform(MockMvcRequestBuilders.post("/internal/check").header("X-Ward-Key", "guess"));

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    void rightKeyRunsWithoutLoginOrCsrf() {
        ApiResponse r = perform(MockMvcRequestBuilders.post("/internal/check").header("X-Ward-Key", INTERNAL_KEY))
                .expect(200);

        assertThat(r.str("$.ran")).isEqualTo("true");
        assertThat(r.integer("$.projects")).isGreaterThanOrEqualTo(0);
    }

    @Test
    void getDoesNotRun() {
        ApiResponse r = perform(MockMvcRequestBuilders.get("/internal/check").header("X-Ward-Key", INTERNAL_KEY));

        assertThat(r.status()).isIn(404, 405);
    }
}
