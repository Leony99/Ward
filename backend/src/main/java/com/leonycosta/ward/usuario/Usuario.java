package com.leonycosta.ward.usuario;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

// Quem usa o Ward. Não tem senha: entra pelo GitHub ou pelo Google (ver LoginExterno).
@Entity
@Table(name = "usuario")
@Getter
@Setter
@NoArgsConstructor
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // sempre em minúsculas: é o que liga o login do GitHub ao do Google
    @Column(nullable = false, unique = true)
    private String email;

    private String nome;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm = Instant.now();

    public Usuario(String email, String nome, String avatarUrl) {
        this.email = email;
        this.nome = nome;
        this.avatarUrl = avatarUrl;
    }
}
