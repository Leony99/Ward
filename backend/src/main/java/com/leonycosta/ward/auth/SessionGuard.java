package com.leonycosta.ward.auth;

import com.leonycosta.ward.config.LocalizedException;
import com.leonycosta.ward.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.UUID;

// On every API call of a signed-in person, not only at sign-in: the account still exists and its e-mail is still on
// the allow-list (ward.allowed-emails). If not, every session of the person ends (SessionController.endAll) and the
// call gets 401, so the screen goes back to sign-in. Without it, someone taken off the list, or a stolen cookie,
// would keep working until the session ran out.
@Component
public class SessionGuard implements HandlerInterceptor {

    static final class AccessEndedException extends LocalizedException {

        private static final long serialVersionUID = 1L;

        AccessEndedException() {
            super(HttpStatus.UNAUTHORIZED, null, "error.account.gone");
        }
    }

    private final UserRepository users;
    private final ExternalLoginService logins;
    private final SessionController sessions;

    public SessionGuard(UserRepository users, ExternalLoginService logins, SessionController sessions) {
        this.users = users;
        this.logins = logins;
        this.sessions = sessions;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof OAuth2User)) {
            return true;
        }
        UUID id = CurrentUser.id(auth);
        boolean allowed = users.findById(id).map(u -> logins.allows(u.getEmail())).orElse(false);
        if (!allowed) {
            sessions.endAll(auth);
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            SecurityContextHolder.clearContext();
            throw new AccessEndedException();
        }
        return true;
    }
}
