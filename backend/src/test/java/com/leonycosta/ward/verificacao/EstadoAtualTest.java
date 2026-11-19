package com.leonycosta.ward.verificacao;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// O EstadoAtual lembra quais partes foram "esquecidas" (removidas ou com endereço novo) para um ciclo em andamento
// descartar o resultado delas. Essa lembrança só serve até o fim do ciclo seguinte: depois, sai da memória.
class EstadoAtualTest {

    @Test
    void esquecidaAntesDoCicloSaiDaListaNoFimDele() {
        EstadoAtual estado = new EstadoAtual();
        estado.esquecer(List.of(UUID.randomUUID(), UUID.randomUUID()));

        long inicioDoCiclo = estado.geracao();
        estado.limparEsquecidasAte(inicioDoCiclo);

        assertThat(estado.esquecidasGuardadas()).isZero();
    }

    @Test
    void esquecidaDuranteOCicloContinuaValendoParaEle() {
        EstadoAtual estado = new EstadoAtual();
        UUID parte = UUID.randomUUID();
        long inicioDoCiclo = estado.geracao();

        estado.esquecer(List.of(parte));
        estado.limparEsquecidasAte(inicioDoCiclo);

        assertThat(estado.esquecidaDesde(parte, inicioDoCiclo)).isTrue();
        assertThat(estado.esquecidasGuardadas()).isEqualTo(1);
    }

    @Test
    void naoGuardaEstadoDeParteEsquecidaDepoisQueOCicloComecou() {
        EstadoAtual estado = new EstadoAtual();
        UUID parte = UUID.randomUUID();
        long inicioDoCiclo = estado.geracao();
        // a pessoa troca o endereço da parte enquanto o ciclo ainda verificava o antigo
        estado.esquecer(List.of(parte));

        boolean guardou = estado.guardarSeNaoEsquecida(parte, EstadoParte.inicial(true, null, true), inicioDoCiclo);

        assertThat(guardou).isFalse();
        assertThat(estado.de(parte)).isEmpty();
    }

    @Test
    void guardaEstadoDeParteQueNaoFoiEsquecida() {
        EstadoAtual estado = new EstadoAtual();
        UUID parte = UUID.randomUUID();
        long inicioDoCiclo = estado.geracao();

        boolean guardou = estado.guardarSeNaoEsquecida(parte, EstadoParte.inicial(false, null, false), inicioDoCiclo);

        assertThat(guardou).isTrue();
        assertThat(estado.de(parte)).isPresent();
    }

    @Test
    void esquecerEGuardarAoMesmoTempoNuncaDeixaEstadoVelho() throws Exception {
        // muitas vezes: uma thread guarda (o ciclo) enquanto outra esquece (a edição do projeto)
        for (int i = 0; i < 2000; i++) {
            EstadoAtual estado = new EstadoAtual();
            UUID parte = UUID.randomUUID();
            long inicioDoCiclo = estado.geracao();
            Thread edicao = Thread.ofVirtual().start(() -> estado.esquecer(List.of(parte)));
            estado.guardarSeNaoEsquecida(parte, EstadoParte.inicial(true, null, true), inicioDoCiclo);
            edicao.join();

            // depois das duas, a parte foi esquecida: não pode sobrar estado dela
            assertThat(estado.de(parte)).as("rodada %d", i).isEmpty();
        }
    }

    @Test
    void muitosCiclosNaoAcumulam() {
        EstadoAtual estado = new EstadoAtual();
        for (int i = 0; i < 1000; i++) {
            long inicioDoCiclo = estado.geracao();
            estado.esquecer(List.of(UUID.randomUUID()));
            estado.limparEsquecidasAte(inicioDoCiclo);
        }

        // só a última (esquecida durante o último ciclo) continua guardada
        assertThat(estado.esquecidasGuardadas()).isEqualTo(1);
    }
}
