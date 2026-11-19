package com.leonycosta.ward.usuario;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

// Uma forma de entrar de um usuário: (GITHUB, id da pessoa no GitHub) ou (GOOGLE, id da pessoa no Google).
// O id externo nunca muda, mesmo que a pessoa troque o e-mail ou o nome no provedor.
@Entity
@Table(name = "login_externo")
@Getter
@NoArgsConstructor
public class LoginExterno {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provedor provedor;

    @Column(name = "id_externo", nullable = false)
    private String idExterno;

    public LoginExterno(Usuario usuario, Provedor provedor, String idExterno) {
        this.usuario = usuario;
        this.provedor = provedor;
        this.idExterno = idExterno;
    }
}
