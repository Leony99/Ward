package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.usuario.Provedor;
import com.leonycosta.ward.usuario.Usuario;
import com.leonycosta.ward.usuario.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Quem entra pelo GitHub ou pelo Google vira um usuário do Ward; o mesmo e-mail liga os dois logins.
class ServicoLoginExternoTest extends IntegrationTest {

    @Autowired
    ServicoLoginExterno servico;

    @Autowired
    UsuarioRepository usuarios;

    @Autowired
    JdbcTemplate jdbc;

    private int loginsDo(UUID usuarioId) {
        return jdbc.queryForObject("select count(*) from login_externo where usuario_id = ?", Integer.class, usuarioId);
    }

    @Test
    void primeiroLoginCriaUsuarioELoginExterno() {
        String email = "ana-" + unico() + "@teste.com";

        UUID id = servico.entrar(Provedor.GITHUB, "gh-" + unico(), email, true, "Ana", "https://avatar/ana");

        Usuario u = usuarios.findById(id).orElseThrow();
        assertThat(u.getEmail()).isEqualTo(email);
        assertThat(u.getNome()).isEqualTo("Ana");
        assertThat(u.getAvatarUrl()).isEqualTo("https://avatar/ana");
        assertThat(loginsDo(id)).isEqualTo(1);
    }

    @Test
    void mesmoEmailPorOutroProvedorLigaAoMesmoUsuario() {
        String email = "bia-" + unico() + "@teste.com";

        UUID peloGithub = servico.entrar(Provedor.GITHUB, "gh-" + unico(), email, true, "Bia", null);
        UUID peloGoogle = servico.entrar(Provedor.GOOGLE, "go-" + unico(), email, true, "Bia G", null);

        assertThat(peloGoogle).isEqualTo(peloGithub);
        assertThat(loginsDo(peloGithub)).isEqualTo(2);
    }

    @Test
    void mesmoProvedorEIdDevolveMesmoUsuarioEAtualizaNomeEAvatar() {
        String idGithub = "gh-" + unico();
        String email = "caio-" + unico() + "@teste.com";
        UUID primeiro = servico.entrar(Provedor.GITHUB, idGithub, email, true, "Caio", "https://avatar/1");

        UUID segundo = servico.entrar(Provedor.GITHUB, idGithub, email, true, "Caio Silva", "https://avatar/2");

        assertThat(segundo).isEqualTo(primeiro);
        Usuario u = usuarios.findById(primeiro).orElseThrow();
        assertThat(u.getNome()).isEqualTo("Caio Silva");
        assertThat(u.getAvatarUrl()).isEqualTo("https://avatar/2");
        assertThat(loginsDo(primeiro)).isEqualTo(1);
    }

    @Test
    void emailNaoVerificadoERecusado() {
        assertThatThrownBy(() -> servico.entrar(Provedor.GITHUB, "gh-" + unico(), "dani-" + unico() + "@teste.com",
                false, "Dani", null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo("nao_autorizado");
    }

    @Test
    void emailForaDaListaERecusado() {
        assertThatThrownBy(() -> servico.entrar(Provedor.GOOGLE, "go-" + unico(), "intruso@outro.com", true, "X", null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo("nao_autorizado");
        assertThat(usuarios.findByEmail("intruso@outro.com")).isEmpty();
    }

    @Test
    void listaComparaSemMaiusculasEGuardaEmailEmMinusculas() {
        // na lista está "Leony@Exemplo.com"
        UUID id = servico.entrar(Provedor.GITHUB, "gh-" + unico(), "LEONY@exemplo.COM", true, "Leony", null);

        assertThat(usuarios.findById(id).orElseThrow().getEmail()).isEqualTo("leony@exemplo.com");
    }
}
