package com.leonycosta.ward.alerta.dto;

import com.leonycosta.ward.alerta.TipoCanal;

// destinoMascarado: o e-mail inteiro; no Discord, só o final ("…/xyz_9"), para a pessoa reconhecer qual é.
// disponivel = false: o canal ainda não funciona (WhatsApp).
public record CanalResposta(TipoCanal tipo, boolean ativo, String destinoMascarado, boolean disponivel) {
}
