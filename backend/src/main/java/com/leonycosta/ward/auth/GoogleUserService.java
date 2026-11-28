package com.leonycosta.ward.auth;

import com.leonycosta.ward.user.Provider;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

// Google sign-in (OpenID Connect). Google states in the token itself whether the e-mail is verified (email_verified).
@Service
public class GoogleUserService extends OidcUserService {

    private final ExternalLoginService loginService;

    public GoogleUserService(ExternalLoginService loginService) {
        this.loginService = loginService;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest req) throws OAuth2AuthenticationException {
        try {
            return signIn(req);
        } catch (OAuth2AuthenticationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw LoginFailureHandler.unexpected("Google", e);
        }
    }

    private OidcUser signIn(OidcUserRequest req) {
        OidcUser fromGoogle = super.loadUser(req);

        var id = loginService.signIn(Provider.GOOGLE, fromGoogle.getSubject(), fromGoogle.getEmail(),
                Boolean.TRUE.equals(fromGoogle.getEmailVerified()), fromGoogle.getFullName(), fromGoogle.getPicture());

        // the Ward id goes along with Google's data; DefaultOidcUser merges everything into the attributes
        Map<String, Object> claims = new HashMap<>();
        if (fromGoogle.getUserInfo() != null) {
            claims.putAll(fromGoogle.getUserInfo().getClaims());
        }
        claims.put(CurrentUser.ATTRIBUTE, id.toString());
        // named by the Ward id, as with GitHub: one person, one index of sessions
        return new DefaultOidcUser(fromGoogle.getAuthorities(), fromGoogle.getIdToken(), new OidcUserInfo(claims),
                CurrentUser.ATTRIBUTE);
    }
}
