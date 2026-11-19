package com.leonycosta.ward.auth;

import com.leonycosta.ward.usuario.LoginExterno;
import com.leonycosta.ward.usuario.LoginExternoRepository;
import com.leonycosta.ward.usuario.Provedor;
import com.leonycosta.ward.usuario.Usuario;
import com.leonycosta.ward.usuario.UsuarioRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// Transforma um login no GitHub ou no Google num usuário do Ward.
//
//   1. O provedor precisa garantir que o e-mail é da pessoa (verificado). Sem isso, alguém poderia
//      criar uma conta no GitHub com o e-mail de outra pessoa e entrar no Ward como ela.
//   2. O e-mail precisa estar na lista de permitidos (WARD_EMAILS_PERMITIDOS), enquanto o Ward for só do dono.
//   3. Já entrou antes por este provedor? Devolve o mesmo usuário (e atualiza nome e foto).
//      Já entrou por OUTRO provedor com o mesmo e-mail? Liga este login ao usuário que já existe.
//      Nunca entrou? Cria o usuário.
@Service
public class ServicoLoginExterno {

    // código do erro que a tela de login recebe em /entrar?erro=nao-autorizado
    static final String NAO_AUTORIZADO = "nao_autorizado";

    private final UsuarioRepository usuarios;
    private final LoginExternoRepository logins;
    // e-mails completos ("ana@x.com") ou domínios inteiros ("@x.com"), já em minúsculas
    private final List<String> permitidos;

    public ServicoLoginExterno(UsuarioRepository usuarios, LoginExternoRepository logins,
                               @Value("${ward.emails-permitidos:}") String permitidos) {
        this.usuarios = usuarios;
        this.logins = logins;
        this.permitidos = Arrays.stream(permitidos.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
    }

    // Devolve o id do usuário do Ward. Lança OAuth2AuthenticationException("nao_autorizado") se não puder entrar.
    @Transactional
    public UUID entrar(Provedor provedor, String idExterno, String email, boolean emailVerificado,
                       String nome, String avatarUrl) {
        if (email == null || email.isBlank() || !emailVerificado) {
            throw naoAutorizado("O provedor não confirmou o e-mail da conta.");
        }
        String emailNormalizado = email.trim().toLowerCase(Locale.ROOT);
        if (!permitido(emailNormalizado)) {
            throw naoAutorizado("Este e-mail não tem acesso ao Ward.");
        }

        Usuario usuario = logins.findByProvedorAndIdExterno(provedor, idExterno)
                .map(LoginExterno::getUsuario)
                .orElseGet(() -> ligarNovoLogin(provedor, idExterno, emailNormalizado));
        usuario.setNome(nome);
        usuario.setAvatarUrl(avatarUrl);
        return usuario.getId();
    }

    private Usuario ligarNovoLogin(Provedor provedor, String idExterno, String email) {
        Usuario usuario = usuarios.findByEmail(email)
                .orElseGet(() -> usuarios.save(new Usuario(email, null, null)));
        logins.save(new LoginExterno(usuario, provedor, idExterno));
        return usuario;
    }

    private boolean permitido(String email) {
        return permitidos.stream().anyMatch(p -> p.startsWith("@") ? email.endsWith(p) : email.equals(p));
    }

    private static OAuth2AuthenticationException naoAutorizado(String motivo) {
        return new OAuth2AuthenticationException(new OAuth2Error(NAO_AUTORIZADO, motivo, null));
    }
}
