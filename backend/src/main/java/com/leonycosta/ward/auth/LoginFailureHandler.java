package com.leonycosta.ward.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;

// Where the screen goes back to when sign-in fails:
//   - account not on the allow list, or unverified e-mail → /sign-in?error=unauthorized
//     ("This account does not have access to Ward.")
//   - anything else (the person cancelled on GitHub/Google, GitHub did not answer, a bug…) → /sign-in?error=login-failed
//     ("Could not sign in. Please try again."), so nobody who just cancelled is told they have no access.
class LoginFailureHandler implements AuthenticationFailureHandler {

    static final String LOGIN_FAILED = "login_failed";

    private static final Logger log = LoggerFactory.getLogger(LoginFailureHandler.class);

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException e) throws IOException {
        boolean notAllowed = e instanceof OAuth2AuthenticationException oauth
                && ExternalLoginService.NOT_ALLOWED.equals(oauth.getError().getErrorCode());
        response.sendRedirect(request.getContextPath() + (notAllowed ? "/sign-in?error=unauthorized" : "/sign-in?error=login-failed"));
    }

    // An unexpected error while signing in (a bug, the database down…). Spring Security only sends sign-in
    // failures to this handler when they are an AuthenticationException; anything else would end on Spring's
    // error page. So the sign-in services turn it into one: the details go to the log, the screen gets login-failed.
    static OAuth2AuthenticationException unexpected(String provider, RuntimeException e) {
        log.error("Unexpected error while signing in with {}", provider, e);
        return new OAuth2AuthenticationException(new OAuth2Error(LOGIN_FAILED, "Could not sign in.", null), e);
    }
}
