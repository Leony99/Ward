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
