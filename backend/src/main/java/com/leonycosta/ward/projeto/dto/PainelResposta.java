package com.leonycosta.ward.projeto.dto;

import java.time.Instant;
import java.util.List;

// O painel inteiro: os projetos do usuário e a hora do último ciclo de verificação (null até o primeiro ciclo).
public record PainelResposta(Instant ultimaVerificacao, List<ProjetoResposta> projetos) {
}
