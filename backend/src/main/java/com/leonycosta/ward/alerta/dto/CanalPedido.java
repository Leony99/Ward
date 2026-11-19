package com.leonycosta.ward.alerta.dto;

import com.leonycosta.ward.alerta.TipoCanal;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// destino nulo = manter o que já está salvo (a tela nunca recebe o webhook inteiro, então não tem como reenviá-lo).
// No e-mail, destino vazio = usar o e-mail da conta.
public record CanalPedido(@NotNull TipoCanal tipo, boolean ativo, @Size(max = 500) String destino) {
}
