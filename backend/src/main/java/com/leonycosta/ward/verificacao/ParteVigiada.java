package com.leonycosta.ward.verificacao;

import java.util.UUID;

// Uma parte com endereço, pronta para o ciclo de verificação, com o que o alerta precisa saber dela.
public record ParteVigiada(UUID parteId, String parteNome, String url, UUID projetoId, String projetoNome,
                           UUID usuarioId) {
}
