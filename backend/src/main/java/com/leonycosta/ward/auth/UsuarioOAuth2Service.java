package com.leonycosta.ward.auth;

import com.leonycosta.ward.config.ClienteHttp;
import com.leonycosta.ward.usuario.Provedor;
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

// Login pelo GitHub. O /user do GitHub só traz o e-mail se ele for público, e não diz se é verificado,
// então o e-mail vem sempre do /user/emails (escopo user:email): o principal, e só se estiver verificado.
@Service
public class UsuarioOAuth2Service extends DefaultOAuth2UserService {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LISTA_DE_EMAILS =
            new ParameterizedTypeReference<>() {
            };

    static final String GITHUB_INDISPONIVEL = "github_indisponivel";

    private final ServicoLoginExterno servicoLogin;
    private final RestClient github;

    @Autowired
    public UsuarioOAuth2Service(ServicoLoginExterno servicoLogin, RestClient.Builder builder) {
        this(servicoLogin, builder, "https://api.github.com", ClienteHttp.TEMPO_LIMITE);
    }

    // com tempo limite: se o GitHub travar, o login falha em poucos segundos em vez de ficar pendurado
    UsuarioOAuth2Service(ServicoLoginExterno servicoLogin, RestClient.Builder builder, String baseUrl, Duration limite) {
        this.servicoLogin = servicoLogin;
        this.github = builder.clone().baseUrl(baseUrl).requestFactory(ClienteHttp.comTempoLimite(limite)).build();
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest req) throws OAuth2AuthenticationException {
        OAuth2User doGithub = super.loadUser(req);

        Optional<String> email = emailPrincipalVerificado(buscarEmails(req.getAccessToken().getTokenValue()));

        var id = servicoLogin.entrar(Provedor.GITHUB, String.valueOf(doGithub.getAttribute("id")),
                email.orElse(null), email.isPresent(),
                nome(doGithub), doGithub.getAttribute("avatar_url"));

        Map<String, Object> atributos = new HashMap<>(doGithub.getAttributes());
        atributos.put(UsuarioLogado.ATRIBUTO, id.toString());
        return new DefaultOAuth2User(doGithub.getAuthorities(), atributos, "id");
    }

    // Os e-mails da conta no GitHub. Se o GitHub não responder a tempo, o login falha com "github_indisponivel"
    // (a tela mostra "não foi possível entrar, tente de novo"), sem expor detalhes.
    List<Map<String, Object>> buscarEmails(String token) {
        try {
            List<Map<String, Object>> emails = github.get().uri("/user/emails")
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .retrieve()
                    .body(LISTA_DE_EMAILS);
            return emails == null ? List.of() : emails;
        } catch (RestClientException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error(GITHUB_INDISPONIVEL, "O GitHub não respondeu.", null), e);
        }
    }

    // O e-mail principal da conta do GitHub, se ele estiver verificado
    static Optional<String> emailPrincipalVerificado(List<Map<String, Object>> emails) {
        return emails.stream()
                .filter(e -> Boolean.TRUE.equals(e.get("primary")) && Boolean.TRUE.equals(e.get("verified")))
                .map(e -> (String) e.get("email"))
                .findFirst();
    }

    // o nome público do perfil; quem não preencheu tem só o login (ex.: "Leony99")
    private static String nome(OAuth2User u) {
        String nome = u.getAttribute("name");
        return nome != null ? nome : u.getAttribute("login");
    }
}
