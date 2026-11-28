package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.user.User;
import com.leonycosta.ward.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// A session lasts 7 days; whether the person may still use Ward is checked on every call, not only at sign-in; and
// "sign out everywhere" ends every session of the person (a stolen cookie stops working).
class SessionTest extends IntegrationTest {

    @Autowired
    UserRepository users;

    @Autowired
    FindByIndexNameSessionRepository<? extends Session> sessions;

    @Test
    void anEmailTakenOffTheListLosesAccessAtTheNextCall() {
        // signed in while allowed; the list no longer has this e-mail
        UUID id = users.save(new User("gone-" + unique() + "@elsewhere.com", "Gone", null)).getId();

        assertThat(get("/api/projects", asUser(id)).status()).isEqualTo(401);
        assertThat(get("/api/me", asUser(id)).status()).isEqualTo(401);
    }

    @Test
    void someoneStillOnTheListKeepsAccess() {
        get("/api/projects", asUser(newUser())).expect(200);
    }

    @Test
    void signingOutEverywhereEndsEverySessionOfThePerson() {
        UUID id = newUser();
        UUID other = newUser();
        String a = session(id);
        String b = session(id);
        String theirs = session(other);

        post("/api/sessions/sign-out-everywhere", null, asUser(id)).expect(204);

        assertThat(sessions.findById(a)).isNull();
        assertThat(sessions.findById(b)).isNull();
        assertThat(sessions.findById(theirs)).isNotNull();
    }

    @Test
    void aSessionLastsSevenDays() {
        assertThat(sessions.createSession().getMaxInactiveInterval()).isEqualTo(Duration.ofDays(7));
    }

    // a saved session of this person, as a sign-in leaves it
    @SuppressWarnings("unchecked")
    private String session(UUID user) {
        var repository = (FindByIndexNameSessionRepository<Session>) sessions;
        Session s = repository.createSession();
        s.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, user.toString());
        repository.save(s);
        return s.getId();
    }
}
