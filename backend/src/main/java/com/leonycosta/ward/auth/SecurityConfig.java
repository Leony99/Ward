package com.leonycosta.ward.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

import java.nio.charset.StandardCharsets;

// Who can access what.
//
//   /api/**        signed in only (session). Without a session: 401 as JSON, so the screen redirects to /sign-in.
//   /oauth2/**     start of the GitHub or Google sign-in (Spring handles everything)
//   /internal/**   called by Cloud Scheduler, protected by its own key (CheckController)
//   /actuator/health/liveness and /readiness   public: they do not ask the database
//   /actuator/**   signed in only: the full /actuator/health asks the database, and called in a loop by anyone it
//                  would keep Ward's Neon awake (and spend its free hours)
//   the rest       public: the SPA (index.html, assets)
//
// CSRF: the SPA reads the token from the XSRF-TOKEN cookie and sends it back in the X-XSRF-TOKEN header (csrf.spa()).
// spa() already hands out the cookie on the first GET (CsrfCookieTest checks it).
// Without CSRF, another site could make a signed-in browser send a POST to Ward.
//
// Content-Security-Policy (CSP): people paste their keys into these pages, so only Ward's own files run, and they can
// only talk to Ward (connect-src 'self'): even a script that got in some day could not send a key elsewhere. Styles
// allow 'unsafe-inline' for the style attributes the animations set; images also come from the GitHub and Google
// avatars. No page of Ward can be framed (frame-ancestors 'none'). Referrer-Policy: Ward's addresses (a project's id)
// are never sent to another site.
@Configuration
public class SecurityConfig {

    static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline'",
            "img-src 'self' data: https://avatars.githubusercontent.com https://*.googleusercontent.com",
            "font-src 'self' data:",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, GithubUserService github, GoogleUserService google) throws Exception {
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/**").authenticated()
                        .requestMatchers("/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        .requestMatchers("/actuator", "/actuator/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2Login(o -> o
                        .loginPage("/sign-in")
                        .defaultSuccessUrl("/", true)
                        .failureHandler(new LoginFailureHandler())
                        .userInfoEndpoint(u -> u.userService(github).oidcUserService(google)))
                .csrf(c -> c.spa().ignoringRequestMatchers("/internal/**"))
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives(CSP))
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.SAME_ORIGIN)))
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
