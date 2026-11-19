package com.leonycosta.ward.auth;

import com.leonycosta.ward.usuario.Provedor;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

// Login pelo Google (OpenID Connect). O Google já diz no próprio token se o e-mail é verificado (email_verified).
@Service
public class UsuarioOidcService extends OidcUserService {

    private final ServicoLoginExterno servicoLogin;

    public UsuarioOidcService(ServicoLoginExterno servicoLogin) {
        this.servicoLogin = servicoLogin;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest req) throws OAuth2AuthenticationException {
        OidcUser doGoogle = super.loadUser(req);

        var id = servicoLogin.entrar(Provedor.GOOGLE, doGoogle.getSubject(), doGoogle.getEmail(),
                Boolean.TRUE.equals(doGoogle.getEmailVerified()), doGoogle.getFullName(), doGoogle.getPicture());

        // o id do Ward entra junto com os dados do Google; o DefaultOidcUser junta tudo nos atributos
        Map<String, Object> dados = new HashMap<>();
        if (doGoogle.getUserInfo() != null) {
            dados.putAll(doGoogle.getUserInfo().getClaims());
        }
        dados.put(UsuarioLogado.ATRIBUTO, id.toString());
        return new DefaultOidcUser(doGoogle.getAuthorities(), doGoogle.getIdToken(), new OidcUserInfo(dados), "sub");
    }
}
