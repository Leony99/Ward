package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.alerta.TipoAlerta;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

// Quando uma parte é considerada fora, quando avisar e o que gravar no banco.
// Regra: 2 falhas seguidas = fora + um alerta "caiu"; a primeira resposta boa depois disso = alerta "voltou".
class RegraDeAlertaTest {

    private static final Instant T0 = Instant.parse("2026-11-19T13:00:00Z");

    private final RegraDeAlerta regra = new RegraDeAlerta();

    private static ResultadoVerificacao ok(Instant em) {
        return new ResultadoVerificacao(true, 200, null, 80, em);
    }

    private static ResultadoVerificacao falha(Instant em) {
        return new ResultadoVerificacao(false, 503, null, 120, em);
    }

    private static Instant min(int minutos) {
        return T0.plus(Duration.ofMinutes(minutos));
    }

    private static EstadoParte novo() {
        return EstadoParte.inicial(false, null, false);
    }

    // aplica uma sequência de resultados e devolve a última decisão
    private Decisao aplicar(EstadoParte inicio, ResultadoVerificacao... resultados) {
        EstadoParte estado = inicio;
        Decisao d = null;
        for (ResultadoVerificacao r : resultados) {
            d = regra.decidir(estado, r);
            estado = d.novo();
        }
        return d;
    }

    @Test
    void primeiraRespostaBoaDeUmaParteNovaGravaNoAr() {
        Decisao d = regra.decidir(novo(), ok(T0));

        assertThat(d.novo().status()).isEqualTo(StatusParte.NO_AR);
        assertThat(d.novo().codigoHttp()).isEqualTo(200);
        assertThat(d.novo().latenciaMs()).isEqualTo(80);
        assertThat(d.novo().verificadoEm()).isEqualTo(T0);
        assertThat(d.alerta()).isEmpty();
        assertThat(d.gravar()).contains(StatusParte.NO_AR);
    }

    @Test
    void sucessoSemMudancaNaoGravaNemAlerta() {
        Decisao d = aplicar(novo(), ok(min(0)), ok(min(1)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.NO_AR);
        assertThat(d.alerta()).isEmpty();
        assertThat(d.gravar()).isEmpty();
    }

    @Test
    void sucessoDepoisDeReiniciarSemQuedaNaoGrava() {
        // já tinha evento NO_AR no banco: o reinício não é uma mudança
        Decisao d = regra.decidir(EstadoParte.inicial(false, null, true), ok(T0));

        assertThat(d.novo().status()).isEqualTo(StatusParte.NO_AR);
        assertThat(d.gravar()).isEmpty();
    }

    @Test
    void primeiraFalhaMantemOStatusENaoAlerta() {
        Decisao d = aplicar(novo(), ok(min(0)), falha(min(1)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.NO_AR);
        assertThat(d.novo().falhasSeguidas()).isEqualTo(1);
        // a tela continua mostrando a última resposta boa até a queda se confirmar
        assertThat(d.novo().codigoHttp()).isEqualTo(200);
        assertThat(d.novo().verificadoEm()).isEqualTo(min(1));
        assertThat(d.alerta()).isEmpty();
        assertThat(d.gravar()).isEmpty();
    }

    @Test
    void primeiraFalhaLogoAoLigarContinuaVerificando() {
        Decisao d = regra.decidir(novo(), falha(T0));

        assertThat(d.novo().status()).isEqualTo(StatusParte.VERIFICANDO);
        assertThat(d.alerta()).isEmpty();
    }

    @Test
    void segundaFalhaDerrubaAlertaCaiuEGravaFora() {
        Decisao d = aplicar(novo(), ok(min(0)), falha(min(1)), falha(min(2)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.FORA);
        assertThat(d.novo().quedaAlertada()).isTrue();
        assertThat(d.novo().codigoHttp()).isEqualTo(503);
        // a queda começou na primeira falha
        assertThat(d.novo().caiuEm()).isEqualTo(min(1));
        assertThat(d.alerta()).contains(TipoAlerta.CAIU);
        assertThat(d.gravar()).contains(StatusParte.FORA);
    }

    @Test
    void terceiraFalhaNaoAlertaDeNovo() {
        Decisao d = aplicar(novo(), falha(min(0)), falha(min(1)), falha(min(2)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.FORA);
        assertThat(d.novo().falhasSeguidas()).isEqualTo(3);
        assertThat(d.alerta()).isEmpty();
        assertThat(d.gravar()).isEmpty();
    }

    @Test
    void umaFalhaEVoltaNaoAlerta() {
        Decisao d = aplicar(novo(), ok(min(0)), falha(min(1)), ok(min(2)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.NO_AR);
        assertThat(d.novo().falhasSeguidas()).isZero();
        assertThat(d.alerta()).isEmpty();
        assertThat(d.gravar()).isEmpty();
    }

    @Test
    void voltaDepoisDaQuedaAlertaVoltouComTempoFora() {
        // primeira falha às 10:00 (13:00 UTC), queda confirmada às 10:01, volta às 10:07
        Decisao d = aplicar(novo(), falha(min(0)), falha(min(1)), falha(min(4)), ok(min(7)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.NO_AR);
        assertThat(d.novo().quedaAlertada()).isFalse();
        assertThat(d.novo().caiuEm()).isNull();
        assertThat(d.alerta()).contains(TipoAlerta.VOLTOU);
        assertThat(d.foraPor()).isEqualTo(Duration.ofMinutes(7));
        assertThat(d.gravar()).contains(StatusParte.NO_AR);
    }

    @Test
    void estadoCarregadoComQuedaAlertadaNaoAlertaCaiuDeNovo() {
        // o Ward reiniciou durante uma queda já avisada (último evento no banco: FORA)
        EstadoParte depoisDoReinicio = EstadoParte.inicial(true, min(0), true);

        Decisao d = aplicar(depoisDoReinicio, falha(min(10)), falha(min(11)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.FORA);
        assertThat(d.alerta()).isEmpty();
        assertThat(d.gravar()).isEmpty();
    }

    @Test
    void estadoCarregadoComQuedaAlertadaMostraForaJaNaPrimeiraFalha() {
        Decisao d = regra.decidir(EstadoParte.inicial(true, min(0), true), falha(min(10)));

        assertThat(d.novo().status()).isEqualTo(StatusParte.FORA);
    }

    @Test
    void estadoCarregadoComQuedaAlertadaAlertaVoltou() {
        Decisao d = regra.decidir(EstadoParte.inicial(true, min(0), true), ok(min(30)));

        assertThat(d.alerta()).contains(TipoAlerta.VOLTOU);
        assertThat(d.foraPor()).isEqualTo(Duration.ofMinutes(30));
        assertThat(d.gravar()).contains(StatusParte.NO_AR);
    }
}
