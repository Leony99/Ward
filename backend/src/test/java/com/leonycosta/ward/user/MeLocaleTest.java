package com.leonycosta.ward.user;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

// The language saved in the account: the screen saves it with PUT /api/me/locale and reads it in GET /api/me.
class MeLocaleTest extends IntegrationTest {

    @Test
    void newUserHasNoLanguageYet() {
        ApiResponse r = get("/api/me", asUser(newUser())).expect(200);

        assertThat(r.str("$.locale")).isNull();
    }

    @Test
    void savesPortugueseAndEnglish() {
        UUID user = newUser();

        assertThat(put("/api/me/locale", body("locale", "pt-BR"), asUser(user)).expect(200).str("$.locale"))
                .isEqualTo("pt-BR");
        assertThat(get("/api/me", asUser(user)).str("$.locale")).isEqualTo("pt-BR");

        put("/api/me/locale", body("locale", "en"), asUser(user)).expect(200);
        assertThat(get("/api/me", asUser(user)).str("$.locale")).isEqualTo("en");
    }

    @Test
    void unsupportedLanguageGives400InTheRequestLanguage() {
        UUID user = newUser();

        ApiResponse english = put("/api/me/locale", body("locale", "fr"), asUser(user)).expect(400);
        ApiResponse portuguese = put("/api/me/locale", body("locale", "pt"), inPortuguese(asUser(user))).expect(400);

        assertThat(english.str("$.detail")).isEqualTo("Unsupported language. Use \"en\" or \"pt-BR\".");
        assertThat(portuguese.str("$.detail")).isEqualTo("Idioma não suportado. Use \"en\" ou \"pt-BR\".");
        assertThat(get("/api/me", asUser(user)).str("$.locale")).isNull();
    }

    @Test
    void savingDoesNotChangeOtherUsers() {
        UUID me = newUser();
        UUID other = newUser();

        put("/api/me/locale", body("locale", "pt-BR"), asUser(me)).expect(200);

        assertThat(get("/api/me", asUser(other)).str("$.locale")).isNull();
    }

    @Test
    void withoutLoginGives401() {
        // with the CSRF token (otherwise CSRF answers 403 before the login check)
        put("/api/me/locale", body("locale", "en"), csrf()).expect(401);
    }
}
