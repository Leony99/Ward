package com.leonycosta.ward.alert;

import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.support.TestMessages;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

// The alert text in each language: the title, the lines, the date format and the check reasons.
class AlertTextTest {

    private static final Instant AT = Instant.parse("2026-11-19T13:05:00Z");   // 10:05 in São Paulo

    private final AlertText text = new AlertText(TestMessages.messageSource());

    private static AlertMessage down(String error, Locale locale) {
        return new AlertMessage(AlertType.DOWN, "Pack", "Site", "https://8.8.8.8/", null, error, AT, null, locale);
    }

    @Test
    void englishTitlesForEachType() {
        AlertMessage recovered = new AlertMessage(AlertType.RECOVERED, "Pack", "Site", "https://8.8.8.8/", 200, null,
                AT, Duration.ofMinutes(135), Locale.ENGLISH);
        AlertMessage test = new AlertMessage(AlertType.TEST, "Pack", null, null, null, null, AT, null, Locale.ENGLISH);

        assertThat(text.title(down("timed out", Locale.ENGLISH))).isEqualTo("Site is down — Pack");
        assertThat(text.title(recovered)).isEqualTo("Site is back up — Pack");
        assertThat(text.title(test)).isEqualTo("Alert test — Pack");
        assertThat(text.lines(recovered, "https://ward.test")).contains("Down for: 2 h 15 min");
        assertThat(text.lines(test, "https://ward.test"))
                .containsExactly("This is a test from Ward. If it arrived, the channel works.", "Dashboard: https://ward.test");
    }

    @Test
    void portugueseTitlesForEachType() {
        AlertMessage recovered = new AlertMessage(AlertType.RECOVERED, "Pack", "Site", "https://8.8.8.8/", 200, null,
                AT, Duration.ofMinutes(7), Languages.PT_BR);
        AlertMessage test = new AlertMessage(AlertType.TEST, "Pack", null, null, null, null, AT, null, Languages.PT_BR);

        assertThat(text.title(down("timed out", Languages.PT_BR))).isEqualTo("Site caiu — Pack");
        assertThat(text.title(recovered)).isEqualTo("Site voltou — Pack");
        assertThat(text.title(test)).isEqualTo("Teste de alerta — Pack");
        assertThat(text.lines(recovered, "https://ward.test")).contains("Fora por: 7 min", "Quando: 19/11 10:05");
    }

    @Test
    void checkReasonIsTranslated() {
        assertThat(text.lines(down("host not found", Languages.PT_BR), "x")).contains("Motivo: host não encontrado");
        assertThat(text.lines(down("host not found", Locale.ENGLISH), "x")).contains("Reason: host not found");
    }

    @Test
    void unknownReasonGoesOutAsItIs() {
        assertThat(text.lines(down("Connection reset by peer", Languages.PT_BR), "x"))
                .contains("Motivo: Connection reset by peer");
    }

    @Test
    void withoutLocaleItIsEnglish() {
        assertThat(text.title(down("timed out", null))).isEqualTo("Site is down — Pack");
    }
}
