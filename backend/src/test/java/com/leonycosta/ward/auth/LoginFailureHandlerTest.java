package com.leonycosta.ward.auth;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

import static org.assertj.core.api.Assertions.assertThat;

// Where the screen goes back to when sign-in fails. "Account without access" only when that is really the case;
// cancelling on GitHub or GitHub being down show "could not sign in, try again".
class LoginFailureHandlerTest {

    private static String destination(AuthenticationException e) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new LoginFailureHandler().onAuthenticationFailure(new MockHttpServletRequest(), response, e);
        return response.getRedirectedUrl();
    }

    private static OAuth2AuthenticationException oauth(String code) {
        return new OAuth2AuthenticationException(new OAuth2Error(code));
    }

    @Test
    void accountOutsideTheListGoesToUnauthorized() throws Exception {
        assertThat(destination(oauth(ExternalLoginService.NOT_ALLOWED))).isEqualTo("/sign-in?error=unauthorized");
    }

    @Test
    void cancellingAtTheProviderGoesToLoginFailed() throws Exception {
        // GitHub and Google return error=access_denied when the person clicks "cancel"
        assertThat(destination(oauth("access_denied"))).isEqualTo("/sign-in?error=login-failed");
    }

    @Test
    void githubDownGoesToLoginFailed() throws Exception {
        assertThat(destination(oauth(GithubUserService.GITHUB_UNAVAILABLE))).isEqualTo("/sign-in?error=login-failed");
    }

    @Test
    void unexpectedErrorGoesToLoginFailed() throws Exception {
        assertThat(destination(LoginFailureHandler.unexpected("GitHub", new IllegalStateException("bug"))))
                .isEqualTo("/sign-in?error=login-failed");
    }

    @Test
    void otherErrorGoesToLoginFailed() throws Exception {
        assertThat(destination(new BadCredentialsException("x"))).isEqualTo("/sign-in?error=login-failed");
    }
}
