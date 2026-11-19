package com.leonycosta.ward.alerta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Um canal de um projeto. O destino (e-mail ou webhook) fica cifrado; nulo no e-mail = o e-mail da conta.
@Entity
@Table(name = "canal_alerta")
@Getter
@Setter
@NoArgsConstructor
public class CanalAlerta {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "projeto_id", nullable = false, updatable = false)
    private UUID projetoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TipoCanal tipo;

    @Column(nullable = false)
    private boolean ativo;

    @Column(name = "destino_cifrado")
    private byte[] destinoCifrado;

    public CanalAlerta(UUID projetoId, TipoCanal tipo) {
        this.projetoId = projetoId;
        this.tipo = tipo;
    }
}
