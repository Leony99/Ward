package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.alerta.TipoAlerta;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

// A regra que decide, a cada verificação, o status da parte, se avisa e se grava no banco.
//
//   Resposta boa:
//     - depois de uma queda avisada → NO_AR, alerta VOLTOU (com o tempo fora), grava NO_AR
//     - parte que nunca teve evento  → NO_AR, grava NO_AR (o primeiro registro dela)
//     - senão                        → NO_AR, nada a gravar
//   Falha:
//     - queda já avisada             → FORA, sem alerta, sem gravar (não repete o aviso)
//     - 1ª falha                     → mantém o status e o que a tela mostra (pode ser só uma oscilação)
//     - 2ª falha seguida             → FORA, alerta CAIU, grava FORA
//     - 3ª em diante                 → continua FORA, sem novo alerta
//
// Não tem estado próprio nem acessa banco: recebe o estado atual e devolve o novo. Por isso é testada sem Spring.
@Component
public class RegraDeAlerta {

    private static final int FALHAS_PARA_CAIR = 2;

    public Decisao decidir(EstadoParte atual, ResultadoVerificacao r) {
        return r.noAr() ? sucesso(atual, r) : falha(atual, r);
    }

    private static Decisao sucesso(EstadoParte atual, ResultadoVerificacao r) {
        EstadoParte novo = new EstadoParte(StatusParte.NO_AR, r.codigoHttp(), null, r.latenciaMs(), r.em(),
                0, false, null, true);
        if (atual.quedaAlertada()) {
            Duration foraPor = atual.caiuEm() == null ? null : Duration.between(atual.caiuEm(), r.em());
            return new Decisao(novo, Optional.of(TipoAlerta.VOLTOU), Optional.of(StatusParte.NO_AR), foraPor);
        }
        Optional<StatusParte> gravar = atual.temEvento() ? Optional.empty() : Optional.of(StatusParte.NO_AR);
        return new Decisao(novo, Optional.empty(), gravar, null);
    }

    private static Decisao falha(EstadoParte atual, ResultadoVerificacao r) {
        int falhas = atual.falhasSeguidas() + 1;
        // a queda começa na primeira falha da sequência
        var caiuEm = atual.falhasSeguidas() == 0 && !atual.quedaAlertada() ? r.em() : atual.caiuEm();

        if (atual.quedaAlertada()) {
            EstadoParte novo = fora(r, falhas, caiuEm, atual.temEvento());
            return new Decisao(novo, Optional.empty(), Optional.empty(), null);
        }
        if (falhas < FALHAS_PARA_CAIR) {
            // ainda pode ser uma oscilação: a tela continua com a última resposta, só a hora muda
            EstadoParte novo = new EstadoParte(atual.status(), atual.codigoHttp(), atual.erro(), atual.latenciaMs(),
                    r.em(), falhas, false, caiuEm, atual.temEvento());
            return new Decisao(novo, Optional.empty(), Optional.empty(), null);
        }
        EstadoParte novo = fora(r, falhas, caiuEm, true);
        return new Decisao(novo, Optional.of(TipoAlerta.CAIU), Optional.of(StatusParte.FORA), null);
    }

    private static EstadoParte fora(ResultadoVerificacao r, int falhas, Instant caiuEm, boolean temEvento) {
        return new EstadoParte(StatusParte.FORA, r.codigoHttp(), r.erro(), r.latenciaMs(), r.em(),
                falhas, true, caiuEm, temEvento);
    }
}
