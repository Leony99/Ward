package com.leonycosta.ward.projeto;

import com.leonycosta.ward.auth.UsuarioLogado;
import com.leonycosta.ward.projeto.dto.PainelResposta;
import com.leonycosta.ward.projeto.dto.ProjetoPedido;
import com.leonycosta.ward.projeto.dto.ProjetoResposta;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/projetos")
public class ProjetoController {

    private final ServicoProjeto servico;

    public ProjetoController(ServicoProjeto servico) {
        this.servico = servico;
    }

    @GetMapping
    public PainelResposta painel(Authentication auth) {
        return servico.painel(UsuarioLogado.id(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjetoResposta criar(Authentication auth, @Valid @RequestBody ProjetoPedido pedido) {
        return servico.criar(UsuarioLogado.id(auth), pedido);
    }

    @PutMapping("/{id}")
    public ProjetoResposta editar(Authentication auth, @PathVariable UUID id, @Valid @RequestBody ProjetoPedido pedido) {
        return servico.editar(UsuarioLogado.id(auth), id, pedido);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(Authentication auth, @PathVariable UUID id) {
        servico.excluir(UsuarioLogado.id(auth), id);
    }
}
