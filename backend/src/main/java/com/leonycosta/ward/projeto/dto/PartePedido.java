package com.leonycosta.ward.projeto.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

// Uma parte enviada pela tela. id nulo = parte nova; url vazia ou nula = sem verificação.
public record PartePedido(
        UUID id,
        @NotBlank(message = "A parte precisa de um nome") @Size(max = 60) String nome,
        @Size(max = 60) String provedorRotulo,
        @Size(max = 500) String url) {
}
