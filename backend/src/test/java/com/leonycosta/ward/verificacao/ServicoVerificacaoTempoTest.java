package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.alerta.ServicoAlerta;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// O tempo registrado quando uma verificação não termina normalmente (estoura o teto ou falha com exceção).
// Teste de unidade do ciclo, sem Spring e sem banco: o que interessa é o resultado que chega à regra.
class ServicoVerificacaoTempoTest {

    private final ParteVigiada parte = new ParteVigiada(UUID.randomUUID(), "API", "https://8.8.8.8/",
            UUID.randomUUID(), "Pack", UUID.randomUUID());

    private ResultadoVerificacao resultadoQueChegaARegra(Verificador verificador, Duration teto) {
        CachePartes cache = mock(CachePartes.class);
        when(cache.partes()).thenReturn(List.of(parte));
        RegraDeAlerta regra = mock(RegraDeAlerta.class);
        when(regra.decidir(any(), any())).thenReturn(
                new Decisao(EstadoParte.inicial(false, null, false), Optional.empty(), Optional.empty(), null));
        ServicoVerificacao servico = new ServicoVerificacao(cache, new EstadoAtual(), verificador, regra,
                mock(EventoStatusRepository.class), mock(ServicoAlerta.class), Clock.systemUTC(), teto);

        servico.verificarTudo();

        ArgumentCaptor<ResultadoVerificacao> resultado = ArgumentCaptor.forClass(ResultadoVerificacao.class);
        verify(regra).decidir(any(), resultado.capture());
        return resultado.getValue();
    }

    private static void esperar(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void falhaInesperadaRegistraOTempoQueLevou() {
        Verificador quebra = url -> {
            esperar(300);
            throw new IllegalStateException("bug no verificador");
        };

        ResultadoVerificacao r = resultadoQueChegaARegra(quebra, Duration.ofSeconds(5));

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("erro na verificação");
        assertThat(r.latenciaMs()).isBetween(250L, 2000L);
    }

    @Test
    void estouroDoTetoRegistraOTempoQueEsperou() {
        Verificador lento = url -> {
            esperar(3000);
            return new ResultadoVerificacao(true, 200, null, 3000, java.time.Instant.now());
        };

        ResultadoVerificacao r = resultadoQueChegaARegra(lento, Duration.ofMillis(300));

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("tempo esgotado");
        assertThat(r.latenciaMs()).isBetween(250L, 2000L);
    }
}
