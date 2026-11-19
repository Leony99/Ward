package com.leonycosta.ward.alerta;

import com.leonycosta.ward.alerta.dto.CanalPedido;
import com.leonycosta.ward.alerta.dto.CanalResposta;
import com.leonycosta.ward.auth.UsuarioLogado;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projetos/{projetoId}/alertas")
public class CanaisController {

    private final ServicoCanais servico;

    public CanaisController(ServicoCanais servico) {
        this.servico = servico;
    }

    @GetMapping
    public List<CanalResposta> listar(Authentication auth, @PathVariable UUID projetoId) {
        return servico.listar(UsuarioLogado.id(auth), projetoId);
    }

    @PutMapping
    public List<CanalResposta> salvar(Authentication auth, @PathVariable UUID projetoId,
                                      @Valid @RequestBody List<@Valid CanalPedido> canais) {
        return servico.salvar(UsuarioLogado.id(auth), projetoId, canais);
    }

    @PostMapping("/{tipo}/teste")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void testar(Authentication auth, @PathVariable UUID projetoId, @PathVariable TipoCanal tipo) {
        servico.enviarTeste(UsuarioLogado.id(auth), projetoId, tipo);
    }
}
