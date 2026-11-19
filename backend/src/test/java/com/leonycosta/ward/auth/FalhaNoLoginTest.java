package com.leonycosta.ward.auth;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

import static org.assertj.core.api.Assertions.assertThat;

// Para onde a tela volta quando o login não dá certo. "Conta sem acesso" só quando é mesmo isso;
// cancelar no GitHub ou o GitHub fora do ar mostram "não foi possível entrar, tente de novo".
class FalhaNoLoginTest {

    private static String destino(AuthenticationException e) throws Exception {
        MockHttpServletResponse resposta = new MockHttpServletResponse();
        new FalhaNoLogin().onAuthenticationFailure(new MockHttpServletRequest(), resposta, e);
        return resposta.getRedirectedUrl();
    }

    private static OAuth2AuthenticationException oauth(String codigo) {
        return new OAuth2AuthenticationException(new OAuth2Error(codigo));
    }

    @Test
    void contaForaDaListaVaiParaNaoAutorizado() throws Exception {
        assertThat(destino(oauth("nao_autorizado"))).isEqualTo("/entrar?erro=nao-autorizado");
    }

    @Test
    void cancelarNoProvedorVaiParaFalhaNoLogin() throws Exception {
        // o GitHub e o Google devolvem error=access_denied quando a pessoa clica em "cancelar"
        assertThat(destino(oauth("access_denied"))).isEqualTo("/entrar?erro=falha-no-login");
    }

    @Test
    void githubForaDoArVaiParaFalhaNoLogin() throws Exception {
        assertThat(destino(oauth("github_indisponivel"))).isEqualTo("/entrar?erro=falha-no-login");
    }

    @Test
    void outroErroVaiParaFalhaNoLogin() throws Exception {
        assertThat(destino(new BadCredentialsException("x"))).isEqualTo("/entrar?erro=falha-no-login");
    }
}
