package com.leonycosta.ward.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.UUID;

// Quem está logado. No login, UsuarioOAuth2Service (GitHub) e UsuarioOidcService (Google) guardam o id do
// usuário do Ward num atributo do principal; os controllers leem daqui.
public final class UsuarioLogado {

    public static final String ATRIBUTO = "ward_usuario_id";

    private UsuarioLogado() {
    }

    public static UUID id(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof OAuth2User usuario) {
            Object id = usuario.getAttribute(ATRIBUTO);
            if (id != null) {
                return UUID.fromString(id.toString());
            }
        }
        throw new IllegalStateException("Chamada sem usuário do Ward logado");
    }
}
