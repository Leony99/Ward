package com.leonycosta.ward.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.UUID;

// Who is signed in. On sign-in, GithubUserService and GoogleUserService store the Ward user id in an attribute of
// the principal; controllers read it from here.
public final class CurrentUser {

    public static final String ATTRIBUTE = "ward_user_id";

    private CurrentUser() {
    }

    public static UUID id(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof OAuth2User user) {
            Object id = user.getAttribute(ATTRIBUTE);
            if (id != null) {
                return UUID.fromString(id.toString());
            }
        }
        throw new IllegalStateException("Request without a signed-in Ward user");
    }
}
