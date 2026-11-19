package com.leonycosta.ward.projeto.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Criar ou editar um projeto. A ordem da lista de partes é a ordem das caixas no card.
public record ProjetoPedido(
        @NotBlank(message = "O projeto precisa de um nome") @Size(max = 60) String nome,
        @Size(max = 160) String descricao,
        @NotNull @Valid List<PartePedido> partes) {
}
