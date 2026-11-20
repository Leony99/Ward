package com.leonycosta.ward.user;

import com.leonycosta.ward.auth.CurrentUser;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.config.LocalizedException;
import com.leonycosta.ward.config.RuleViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// GET /api/me: who is signed in (the dashboard's top bar shows the name and picture) and the language they chose.
// PUT /api/me/locale: saves the language chosen on the screen ("en" or "pt-BR"); alerts are written in it.
@RestController
public class MeController {

    public record MeResponse(UUID id, String email, String name, String avatarUrl, String locale) {
    }

    public record LocaleRequest(String locale) {
    }

    // live session of a user that no longer exists (e.g. deleted from the database): 401, and the screen
    // goes back to sign-in
    static class AccountGoneException extends LocalizedException {

        private static final long serialVersionUID = 1L;

        AccountGoneException() {
            super(HttpStatus.UNAUTHORIZED, null, "error.account.gone");
        }
    }

    private final UserRepository users;

    public MeController(UserRepository users) {
        this.users = users;
    }

    @GetMapping("/api/me")
    public MeResponse me(Authentication auth) {
        return response(current(auth));
    }

    @PutMapping("/api/me/locale")
    @Transactional
    public MeResponse saveLocale(Authentication auth, @RequestBody LocaleRequest request) {
        String locale = Languages.savable(request.locale())
                .orElseThrow(() -> new RuleViolationException("error.locale.unsupported"));
        User u = current(auth);
        u.setLocale(locale);
        return response(users.save(u));
    }

    private User current(Authentication auth) {
        return users.findById(CurrentUser.id(auth)).orElseThrow(AccountGoneException::new);
    }

    private static MeResponse response(User u) {
        return new MeResponse(u.getId(), u.getEmail(), u.getName(), u.getAvatarUrl(), u.getLocale());
    }
}
