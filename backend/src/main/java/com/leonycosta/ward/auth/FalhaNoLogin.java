package com.leonycosta.ward.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;

// Para onde a tela volta quando o login não dá certo:
//   - conta fora da lista de permitidos ou e-mail não verificado → /entrar?erro=nao-autorizado
//     ("Esta conta não tem acesso ao Ward.")
//   - qualquer outra coisa (a pessoa cancelou no GitHub/Google, o GitHub não respondeu…) → /entrar?erro=falha-no-login
//     ("Não foi possível entrar. Tente de novo."), para não dizer "sem acesso" a quem só cancelou.
class FalhaNoLogin implements AuthenticationFailureHandler {

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException e) throws IOException {
        boolean semAcesso = e instanceof OAuth2AuthenticationException oauth
                && ServicoLoginExterno.NAO_AUTORIZADO.equals(oauth.getError().getErrorCode());
        response.sendRedirect(request.getContextPath() + (semAcesso ? "/entrar?erro=nao-autorizado" : "/entrar?erro=falha-no-login"));
    }
}
