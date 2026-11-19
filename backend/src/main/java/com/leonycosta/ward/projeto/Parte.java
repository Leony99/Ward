package com.leonycosta.ward.projeto;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Uma caixa do mapa (ex.: "Pack API" no "Google Cloud Run"). Sem url, a parte fica "sem verificação".
@Entity
@Table(name = "parte")
@Getter
@Setter
@NoArgsConstructor
public class Parte {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "projeto_id")
    private Projeto projeto;

    @Column(nullable = false)
    private String nome;

    // texto livre só para a tela (ex.: "Cloudflare Workers"); não muda como a parte é verificada
    @Column(name = "provedor_rotulo")
    private String provedorRotulo;

    private String url;

    // 0, 1, 2...: a ordem das caixas e, por consequência, das setas
    @Column(nullable = false)
    private int posicao;

    public Parte(Projeto projeto) {
        this.projeto = projeto;
    }
}
