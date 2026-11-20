package com.leonycosta.ward.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;

// Where the screen goes back to when sign-in fails:
//   - account not on the allow list, or unverified e-mail → /sign-in?error=unauthorized
//     ("This account does not have access to Ward.")
//   - anything else (the person cancelled on GitHub/Google, GitHub did not answer…) → /sign-in?error=login-failed
//     ("Could not sign in. Please try again."), so nobody who just cancelled is told they have no access.
class LoginFailureHandler implements AuthenticationFailureHandler {

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException e) throws IOException {
        boolean notAllowed = e instanceof OAuth2AuthenticationException oauth
                && ExternalLoginService.NOT_ALLOWED.equals(oauth.getError().getErrorCode());
        response.sendRedirect(request.getContextPath() + (notAllowed ? "/sign-in?error=unauthorized" : "/sign-in?error=login-failed"));
    }
}
