package com.leonycosta.ward.support;

import com.leonycosta.ward.auth.CurrentUser;
import com.leonycosta.ward.auth.ExternalLoginService;
import com.leonycosta.ward.user.Provider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

// Base of the integration tests: starts the whole application (controllers, security, services, JPA)
// connected to TestcontainersConfig's disposable PostgreSQL.
// Spring keeps the built application and reuses it across test classes, so it starts only once.
//
// Tests do not wipe the database between them: each test creates its own data (users with a unique e-mail,
// projects with a unique name), so a test never sees or disturbs another test's data.
@SpringBootTest(properties = {
        // test-only values: they do not depend on .env, which does not exist on GitHub
        "spring.datasource.password=set-by-testcontainers",
        "spring.jpa.show-sql=false",
        // fake login provider credentials: the tests never talk to GitHub or Google
        "spring.security.oauth2.client.registration.github.client-id=github-test",
        "spring.security.oauth2.client.registration.github.client-secret=github-test",
        "spring.security.oauth2.client.registration.google.client-id=google-test",
        "spring.security.oauth2.client.registration.google.client-secret=google-test",
        // who may sign in during tests: any @test.com e-mail and an e-mail with uppercase letters
        "ward.allowed-emails=@test.com, Leony@Example.com",
        // test-only master key: 32 bytes in Base64 ("a-32-byte-key-only-for-the-tests")
        "ward.master-key=YS0zMi1ieXRlLWtleS1vbmx5LWZvci10aGUtdGVzdHM=",
        "ward.resend.api-key=resend-test",
        "ward.dashboard-url=https://ward.test",
        // key that Cloud Scheduler sends on POST /internal/check
        "ward.internal-key=" + IntegrationTest.INTERNAL_KEY,
        "logging.level.root=WARN"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
public abstract class IntegrationTest {

    protected static final String INTERNAL_KEY = "internal-key-for-tests-with-32-chars";

    // MockMvc: makes HTTP requests straight into Spring, without opening a port. It goes through the same security
    // filters, controllers and error handling as a real request.
    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper json;

    // ------------------------------------------------------------------ HTTP calls

    // who: the signed-in user (see asUser) or null for a call without login
    protected ApiResponse call(HttpMethod method, String path, Object body, RequestPostProcessor who) {
        MockHttpServletRequestBuilder req = request(method, path);
        if (who != null) {
            req.with(who);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return perform(req);
    }

    protected ApiResponse perform(RequestBuilder req) {
        try {
            MvcResult r = mvc.perform(req).andReturn();
            return new ApiResponse(r.getResponse().getStatus(), r.getResponse().getContentAsString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to call " + req, e);
        }
    }

    protected ApiResponse get(String path, RequestPostProcessor who) {
        return call(HttpMethod.GET, path, null, who);
    }

    protected ApiResponse post(String path, Object body, RequestPostProcessor who) {
        return call(HttpMethod.POST, path, body, who);
    }

    protected ApiResponse put(String path, Object body, RequestPostProcessor who) {
        return call(HttpMethod.PUT, path, body, who);
    }

    protected ApiResponse delete(String path, RequestPostProcessor who) {
        return call(HttpMethod.DELETE, path, null, who);
    }

    // Builds a JSON body: body("name", "Shop", "description", "Store") becomes {"name":"Shop","description":"Store"}
    protected static Map<String, Object> body(Object... keysAndValues) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    // The providers of a project request, by key, without credentials: [{provider: "fake", credentials: null}]
    protected static List<Map<String, Object>> providers(List<String> keys) {
        return keys.stream().map(k -> body("provider", k, "credentials", null)).toList();
    }

    // The schedule every test project is created with: every 60 min, São Paulo time
    protected static Map<String, Object> defaultSchedule() {
        return body("type", "INTERVAL", "intervalMinutes", 60, "dailyTimes", null, "timeZone", "America/Sao_Paulo");
    }

    // Short random text for unique names
    protected static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    // ------------------------------------------------------------------ who makes the call

    @Autowired
    private ExternalLoginService loginService;

    // The same call, but from a browser in Brazilian Portuguese (Accept-Language: pt-BR)
    protected static RequestPostProcessor inPortuguese(RequestPostProcessor who) {
        return req -> {
            req.addHeader("Accept-Language", "pt-BR");
            return who == null ? req : who.postProcessRequest(req);
        };
    }

    // A new user, created as if they had signed in with GitHub; returns their id in Ward
    protected UUID newUser() {
        return loginService.signIn(Provider.GITHUB, "gh-" + unique(), "user-" + unique() + "@test.com", true,
                "Test User", null);
    }

    // The call goes out as this signed-in user (simulated login session) and with the CSRF token,
    // exactly as the browser would do after login
    protected static RequestPostProcessor asUser(UUID id) {
        RequestPostProcessor login = oauth2Login().attributes(a -> a.put(CurrentUser.ATTRIBUTE, id.toString()));
        return req -> csrf().postProcessRequest(login.postProcessRequest(req));
    }
}
