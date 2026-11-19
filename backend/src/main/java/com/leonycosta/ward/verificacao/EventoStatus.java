package com.leonycosta.ward.verificacao;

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

import java.time.Instant;
import java.util.UUID;

// Uma mudança de status de uma parte (caiu ou voltou). Só as mudanças são gravadas: é isso que deixa o banco
// do Ward dormir entre uma queda e outra.
@Entity
@Table(name = "evento_status")
@Getter
@NoArgsConstructor
public class EventoStatus {

    private static final int MAX_ERRO = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "parte_id", nullable = false)
    private UUID parteId;

    // o endereço verificado: ao religar, o Ward só considera os eventos do endereço atual da parte
    @Column(nullable = false)
    private String url;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusParte status;

    // FORA: quando a queda começou (a primeira falha). NO_AR: quando respondeu.
    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    @Column(name = "codigo_http")
    private Integer codigoHttp;

    private String erro;

    @Column(name = "latencia_ms")
    private Long latenciaMs;

    public EventoStatus(UUID parteId, String url, StatusParte status, Instant ocorridoEm, Integer codigoHttp,
                        String erro, Long latenciaMs) {
        this.parteId = parteId;
        this.url = url;
        this.status = status;
        this.ocorridoEm = ocorridoEm;
        this.codigoHttp = codigoHttp;
        this.erro = erro == null || erro.length() <= MAX_ERRO ? erro : erro.substring(0, MAX_ERRO);
        this.latenciaMs = latenciaMs;
    }
}
