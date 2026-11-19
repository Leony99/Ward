package com.leonycosta.ward.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

import java.nio.charset.StandardCharsets;

// Quem pode acessar o quê.
//
//   /api/**       só com login (sessão). Sem login: 401 em JSON, para a tela redirecionar para /entrar.
//   /oauth2/**    início do login com GitHub ou Google (o Spring cuida de tudo)
//   /interno/**   chamado pelo Cloud Scheduler, protegido por chave própria (VerificacaoController)
//   o resto       público: a SPA (index.html, assets) e /actuator/health
//
// CSRF: a SPA lê o token do cookie XSRF-TOKEN e devolve no cabeçalho X-XSRF-TOKEN (csrf.spa()).
// O spa() já entrega o cookie no primeiro GET (CookieXsrfTest confere).
// Sem isso, outro site poderia fazer o navegador logado mandar um POST para o Ward.
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filtros(HttpSecurity http, UsuarioOAuth2Service github, UsuarioOidcService google) throws Exception {
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2Login(o -> o
                        .loginPage("/entrar")
                        .defaultSuccessUrl("/", true)
                        .failureHandler(new FalhaNoLogin())
                        .userInfoEndpoint(u -> u.userService(github).oidcUserService(google)))
                .csrf(c -> c.spa().ignoringRequestMatchers("/interno/**"))
                .exceptionHandling(e -> e.authenticationEntryPoint((req, resp, ex) -> {
                    resp.setStatus(HttpStatus.UNAUTHORIZED.value());
                    // UTF-8 declarado: sem isso, o "ã" de "Não autenticado" sai em ISO-8859-1 (o padrão do Tomcat)
                    resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    resp.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    resp.getWriter().write("{\"status\":401,\"title\":\"Não autenticado\"}");
                }))
                .logout(l -> l
                        .logoutUrl("/api/sair")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
        return http.build();
    }
}
