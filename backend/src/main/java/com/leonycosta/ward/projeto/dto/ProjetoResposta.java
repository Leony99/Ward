package com.leonycosta.ward.projeto.dto;

import java.util.List;
import java.util.UUID;

public record ProjetoResposta(UUID id, String nome, String descricao, List<ParteResposta> partes) {
}
