package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.user.Provider;
import com.leonycosta.ward.user.User;
import com.leonycosta.ward.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Whoever signs in with GitHub or Google becomes a Ward user; the same e-mail links both logins.
class ExternalLoginServiceTest extends IntegrationTest {

    @Autowired
    ExternalLoginService service;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    private int loginsOf(UUID userId) {
        return jdbc.queryForObject("select count(*) from external_login where user_id = ?", Integer.class, userId);
    }

    @Test
    void firstLoginCreatesUserAndExternalLogin() {
        String email = "ana-" + unique() + "@test.com";

        UUID id = service.signIn(Provider.GITHUB, "gh-" + unique(), email, true, "Ana", "https://avatar/ana");

        User u = users.findById(id).orElseThrow();
        assertThat(u.getEmail()).isEqualTo(email);
        assertThat(u.getName()).isEqualTo("Ana");
        assertThat(u.getAvatarUrl()).isEqualTo("https://avatar/ana");
        assertThat(loginsOf(id)).isEqualTo(1);
    }

    @Test
    void sameEmailThroughAnotherProviderLinksToTheSameUser() {
        String email = "bia-" + unique() + "@test.com";

        UUID viaGithub = service.signIn(Provider.GITHUB, "gh-" + unique(), email, true, "Bia", null);
        UUID viaGoogle = service.signIn(Provider.GOOGLE, "go-" + unique(), email, true, "Bia G", null);

        assertThat(viaGoogle).isEqualTo(viaGithub);
        assertThat(loginsOf(viaGithub)).isEqualTo(2);
    }

    @Test
    void sameProviderAndIdReturnsSameUserAndUpdatesNameAndAvatar() {
        String githubId = "gh-" + unique();
        String email = "caio-" + unique() + "@test.com";
        UUID first = service.signIn(Provider.GITHUB, githubId, email, true, "Caio", "https://avatar/1");

        UUID second = service.signIn(Provider.GITHUB, githubId, email, true, "Caio Silva", "https://avatar/2");

        assertThat(second).isEqualTo(first);
        User u = users.findById(first).orElseThrow();
        assertThat(u.getName()).isEqualTo("Caio Silva");
        assertThat(u.getAvatarUrl()).isEqualTo("https://avatar/2");
        assertThat(loginsOf(first)).isEqualTo(1);
    }

    @Test
    void unverifiedEmailIsRejected() {
        assertThatThrownBy(() -> service.signIn(Provider.GITHUB, "gh-" + unique(), "dani-" + unique() + "@test.com",
                false, "Dani", null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo(ExternalLoginService.NOT_ALLOWED);
    }

    @Test
    void emailOutsideTheListIsRejected() {
        assertThatThrownBy(() -> service.signIn(Provider.GOOGLE, "go-" + unique(), "intruder@other.com", true, "X", null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo(ExternalLoginService.NOT_ALLOWED);
        assertThat(users.findByEmail("intruder@other.com")).isEmpty();
    }

    @Test
    void listIgnoresCaseAndStoresEmailInLowercase() {
        // the list holds "Leony@Example.com"
        UUID id = service.signIn(Provider.GITHUB, "gh-" + unique(), "LEONY@example.COM", true, "Leony", null);

        assertThat(users.findById(id).orElseThrow().getEmail()).isEqualTo("leony@example.com");
    }
}
