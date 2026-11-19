package com.leonycosta.ward.alerta;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

// O texto dos alertas, igual em todos os canais: título e linhas de detalhe.
final class TextoAlerta {

    private static final DateTimeFormatter HORA =
            DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    private TextoAlerta() {
    }

    // "Pack API caiu — Pack", "Pack API voltou — Pack", "Teste de alerta — Pack"
    static String titulo(MensagemAlerta m) {
        return switch (m.tipo()) {
            case CAIU -> m.parte() + " caiu — " + m.projeto();
            case VOLTOU -> m.parte() + " voltou — " + m.projeto();
            case TESTE -> "Teste de alerta — " + m.projeto();
        };
    }

    static List<String> linhas(MensagemAlerta m, String urlPainel) {
        List<String> linhas = new ArrayList<>();
        switch (m.tipo()) {
            case CAIU -> {
                linhas.add("Endereço: " + m.url());
                linhas.add("Motivo: " + (m.codigoHttp() != null ? "HTTP " + m.codigoHttp() : m.erro()));
                linhas.add("Quando: " + HORA.format(m.em()));
            }
            case VOLTOU -> {
                linhas.add("Endereço: " + m.url());
                if (m.foraPor() != null) {
                    linhas.add("Ficou fora: " + duracao(m.foraPor()));
                }
                linhas.add("Quando: " + HORA.format(m.em()));
            }
            case TESTE -> linhas.add("Este é um teste do Ward. Se chegou, o canal está funcionando.");
        }
        linhas.add("Painel: " + urlPainel);
        return linhas;
    }

    // "7 min", "2 h 15 min"
    static String duracao(Duration d) {
        long minutos = Math.max(1, d.toMinutes());
        return minutos < 60 ? minutos + " min" : (minutos / 60) + " h " + (minutos % 60) + " min";
    }
}
