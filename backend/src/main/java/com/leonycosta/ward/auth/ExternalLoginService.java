package com.leonycosta.ward.auth;

import com.leonycosta.ward.user.ExternalLogin;
import com.leonycosta.ward.user.ExternalLoginRepository;
import com.leonycosta.ward.user.Provider;
import com.leonycosta.ward.user.User;
import com.leonycosta.ward.user.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// Turns a GitHub or Google sign-in into a Ward user.
//
//   1. The provider must vouch that the e-mail belongs to the person (verified). Otherwise someone could create
//      a GitHub account with another person's e-mail and sign in to Ward as them.
//   2. The e-mail must be on the allow list (WARD_ALLOWED_EMAILS), while Ward has a single owner.
//   3. Signed in before with this provider? Returns the same user (and updates name and picture).
//      Signed in before with ANOTHER provider and the same e-mail? Links this login to the existing user.
//      Never signed in? Creates the user.
@Service
public class ExternalLoginService {

    // error code that sends the screen to /sign-in?error=unauthorized
    static final String NOT_ALLOWED = "not_allowed";

    private final UserRepository users;
    private final ExternalLoginRepository logins;
    // full e-mails ("ana@x.com") or whole domains ("@x.com"), already lower-cased
    private final List<String> allowed;

    public ExternalLoginService(UserRepository users, ExternalLoginRepository logins,
                                @Value("${ward.allowed-emails:}") String allowed) {
        this.users = users;
        this.logins = logins;
        this.allowed = Arrays.stream(allowed.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
    }

    // Returns the Ward user id. Throws OAuth2AuthenticationException("not_allowed") if the person cannot sign in.
    @Transactional
    public UUID signIn(Provider provider, String externalId, String email, boolean emailVerified,
                       String name, String avatarUrl) {
        if (email == null || email.isBlank() || !emailVerified) {
            throw notAllowed("The provider did not confirm the account's e-mail.");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (!isAllowed(normalizedEmail)) {
            throw notAllowed("This e-mail does not have access to Ward.");
        }

        User user = logins.findByProviderAndExternalId(provider, externalId)
                .map(ExternalLogin::getUser)
                .orElseGet(() -> linkNewLogin(provider, externalId, normalizedEmail));
        user.setName(name);
        user.setAvatarUrl(avatarUrl);
        return user.getId();
    }

    private User linkNewLogin(Provider provider, String externalId, String email) {
        User user = users.findByEmail(email)
                .orElseGet(() -> users.save(new User(email, null, null)));
        logins.save(new ExternalLogin(user, provider, externalId));
        return user;
    }

    // Whether this e-mail may use Ward now (SessionGuard asks it on every call, not only at sign-in)
    public boolean allows(String email) {
        return email != null && isAllowed(email.trim().toLowerCase(Locale.ROOT));
    }

    private boolean isAllowed(String email) {
        return allowed.stream().anyMatch(a -> a.startsWith("@") ? email.endsWith(a) : email.equals(a));
    }

    private static OAuth2AuthenticationException notAllowed(String reason) {
        return new OAuth2AuthenticationException(new OAuth2Error(NOT_ALLOWED, reason, null));
    }
}
