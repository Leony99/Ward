package com.leonycosta.ward.usuario;

import com.leonycosta.ward.auth.UsuarioLogado;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

// GET /api/eu: quem está logado (o topo do painel mostra o nome e a foto).
@RestController
public class EuController {

    public record EuResposta(UUID id, String email, String nome, String avatarUrl) {
    }

    private final UsuarioRepository usuarios;

    public EuController(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    @GetMapping("/api/eu")
    public EuResposta eu(Authentication auth) {
        // sessão viva de um usuário que não existe mais (ex.: apagado do banco): 401, e a tela volta para o login
        Usuario u = usuarios.findById(UsuarioLogado.id(auth))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sua conta não existe mais. Entre de novo."));
        return new EuResposta(u.getId(), u.getEmail(), u.getNome(), u.getAvatarUrl());
    }
}
