package com.leonycosta.ward.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

import java.nio.charset.StandardCharsets;

// Who can access what.
//
//   /api/**        signed in only (session). Without a session: 401 as JSON, so the screen redirects to /sign-in.
//   /oauth2/**     start of the GitHub or Google sign-in (Spring handles everything)
//   /internal/**   called by Cloud Scheduler, protected by its own key (CheckController)
//   the rest       public: the SPA (index.html, assets) and /actuator/health
//
// CSRF: the SPA reads the token from the XSRF-TOKEN cookie and sends it back in the X-XSRF-TOKEN header (csrf.spa()).
// spa() already hands out the cookie on the first GET (CsrfCookieTest checks it).
// Without CSRF, another site could make a signed-in browser send a POST to Ward.
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, GithubUserService github, GoogleUserService google) throws Exception {
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2Login(o -> o
                        .loginPage("/sign-in")
                        .defaultSuccessUrl("/", true)
                        .failureHandler(new LoginFailureHandler())
                        .userInfoEndpoint(u -> u.userService(github).oidcUserService(google)))
                .csrf(c -> c.spa().ignoringRequestMatchers("/internal/**"))
                .exceptionHandling(e -> e.authenticationEntryPoint((req, resp, ex) -> {
                    resp.setStatus(HttpStatus.UNAUTHORIZED.value());
                    // UTF-8 declared explicitly: Tomcat's default is ISO-8859-1, which breaks accented characters
                    resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    resp.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    resp.getWriter().write("{\"status\":401,\"title\":\"Unauthorized\"}");
                }))
                .logout(l -> l
                        .logoutUrl("/api/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
        return http.build();
    }
}
