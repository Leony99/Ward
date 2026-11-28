package com.leonycosta.ward.auth;

import com.leonycosta.ward.config.HttpClients;
import com.leonycosta.ward.user.Provider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// GitHub sign-in. GitHub's /user only includes the e-mail when it is public, and does not say whether it is verified,
// so the e-mail always comes from /user/emails (scope user:email): the primary one, and only if it is verified.
@Service
public class GithubUserService extends DefaultOAuth2UserService {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> EMAIL_LIST =
            new ParameterizedTypeReference<>() {
            };

    static final String GITHUB_UNAVAILABLE = "github_unavailable";

    private final ExternalLoginService loginService;
    private final RestClient github;

    @Autowired
    public GithubUserService(ExternalLoginService loginService, RestClient.Builder builder) {
        this(loginService, builder, "https://api.github.com", HttpClients.TIMEOUT);
    }

    // with a timeout: if GitHub hangs, sign-in fails within seconds instead of hanging
    GithubUserService(ExternalLoginService loginService, RestClient.Builder builder, String baseUrl, Duration timeout) {
        this.loginService = loginService;
        this.github = builder.clone().baseUrl(baseUrl).requestFactory(HttpClients.withTimeout(timeout)).build();
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest req) throws OAuth2AuthenticationException {
        try {
            return signIn(req);
        } catch (OAuth2AuthenticationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw LoginFailureHandler.unexpected("GitHub", e);
        }
    }

    private OAuth2User signIn(OAuth2UserRequest req) {
        OAuth2User fromGithub = super.loadUser(req);

        Optional<String> email = primaryVerifiedEmail(fetchEmails(req.getAccessToken().getTokenValue()));

        // GitHub sends the id as a number. Typed as Object on purpose: getAttribute is generic, and passing it straight
        // to String.valueOf makes Java pick valueOf(char[]), which breaks at runtime (ClassCastException)
        Object githubId = fromGithub.getAttribute("id");
        var id = loginService.signIn(Provider.GITHUB, String.valueOf(githubId),
                email.orElse(null), email.isPresent(),
                name(fromGithub), fromGithub.getAttribute("avatar_url"));

        Map<String, Object> attributes = new HashMap<>(fromGithub.getAttributes());
        attributes.put(CurrentUser.ATTRIBUTE, id.toString());
        // named by the Ward id: the session is indexed by it (SessionController finds every session of the person)
        return new DefaultOAuth2User(fromGithub.getAuthorities(), attributes, CurrentUser.ATTRIBUTE);
    }

    // The account's e-mails on GitHub. If GitHub does not answer in time, sign-in fails with "github_unavailable"
    // (the screen shows "could not sign in, please try again"), without exposing details.
    List<Map<String, Object>> fetchEmails(String token) {
        try {
            List<Map<String, Object>> emails = github.get().uri("/user/emails")
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .retrieve()
                    .body(EMAIL_LIST);
            return emails == null ? List.of() : emails;
        } catch (RestClientException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error(GITHUB_UNAVAILABLE, "GitHub did not answer.", null), e);
        }
    }

    // The primary e-mail of the GitHub account, if it is verified
    static Optional<String> primaryVerifiedEmail(List<Map<String, Object>> emails) {
        return emails.stream()
                .filter(e -> Boolean.TRUE.equals(e.get("primary")) && Boolean.TRUE.equals(e.get("verified")))
                .map(e -> (String) e.get("email"))
                .findFirst();
    }

    // the public profile name; people who never set one only have the login (e.g. "Leony99")
    private static String name(OAuth2User u) {
        String name = u.getAttribute("name");
        return name != null ? name : u.getAttribute("login");
    }
}
