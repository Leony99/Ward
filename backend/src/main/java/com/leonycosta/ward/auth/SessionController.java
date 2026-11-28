package com.leonycosta.ward.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashSet;
import java.util.Set;

// POST /api/sessions/sign-out-everywhere: ends every session of the person, on every device (the profile menu's
// "Sign out everywhere"), this one included. A cookie someone else copied stops working with it.
// Sessions are indexed by the principal's name, which is the Ward user id (GithubUserService, GoogleUserService);
// sessions made before that were named by the provider's own id, and are found by that name too.
@RestController
public class SessionController {

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public SessionController(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    @PostMapping("/api/sessions/sign-out-everywhere")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signOutEverywhere(Authentication auth, HttpServletRequest request) {
        endAll(auth);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    void endAll(Authentication auth) {
        Set<String> names = new LinkedHashSet<>();
        names.add(CurrentUser.id(auth).toString());
        names.add(auth.getName());
        for (String name : names) {
            sessions.findByPrincipalName(name).keySet().forEach(sessions::deleteById);
        }
    }
}
