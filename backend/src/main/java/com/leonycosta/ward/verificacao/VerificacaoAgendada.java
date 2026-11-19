package com.leonycosta.ward.verificacao;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

// Só no desenvolvimento (perfil local, ward.verificacao.agendada=true): o próprio Ward dispara a verificação
// a cada minuto, fazendo o papel do Cloud Scheduler. Em produção fica desligado.
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "ward.verificacao.agendada", havingValue = "true")
public class VerificacaoAgendada {

    private final ServicoVerificacao servico;

    public VerificacaoAgendada(ServicoVerificacao servico) {
        this.servico = servico;
    }

    // fixedDelay: o próximo ciclo começa 1 min depois que o anterior TERMINOU (nunca dois ao mesmo tempo)
    @Scheduled(initialDelay = 5_000, fixedDelay = 60_000)
    void verificar() {
        servico.verificarTudo();
    }
}
