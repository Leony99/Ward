package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.check.ComponentStatus;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.support.TestMessages;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

// The report text in each language: the title, the order of the lines, the reasons and the dates.
class AlertTextTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Instant SLOT = Instant.parse("2026-11-21T09:00:00Z");        // 06:00 in São Paulo
    private static final Instant DOWN_SINCE = Instant.parse("2026-11-21T08:00:00Z");  // 05:00 in São Paulo
    private static final String DASHBOARD = "https://ward.test";

    private final AlertText text = new AlertText(TestMessages.messageSource());

    private static ReportLine up(String name, Change change, Duration downFor) {
        return new ReportLine(name, "https://8.8.8.8/" + name, ComponentStatus.UP, 200, 180L, null, null, change,
                downFor);
    }

    private static ReportLine up(String name) {
        return up(name, Change.NONE, null);
    }

    private static ReportLine down(String name, Change change, Integer http, String error) {
        return new ReportLine(name, "https://8.8.4.4/" + name, ComponentStatus.DOWN, http, 120L, error, DOWN_SINCE,
                change, null);
    }

    private static Report report(Locale locale, ReportLine... lines) {
        return new Report("Pack", SLOT, SAO_PAULO, locale, List.of(lines));
    }

    private Notice en(ReportLine... lines) {
        return text.report(report(Locale.ENGLISH, lines), DASHBOARD);
    }

    private Notice pt(ReportLine... lines) {
        return text.report(report(Languages.PT_BR, lines), DASHBOARD);
    }

    @Test
    void titleWhenOneComponentWentDown() {
        ReportLine api = down("API", Change.WENT_DOWN, 503, null);

        assertThat(en(up("Site"), api).title()).isEqualTo("Pack — API is down · check of 06:00");
        assertThat(pt(up("Site"), api).title()).isEqualTo("Pack — API fora do ar · checagem das 06:00");
    }

    @Test
    void titleWhenOneComponentCameBack() {
        ReportLine api = up("API", Change.CAME_BACK, Duration.ofHours(2));

        assertThat(en(api).title()).isEqualTo("Pack — API is up · check of 06:00");
        assertThat(pt(api).title()).isEqualTo("Pack — API no ar · checagem das 06:00");
    }

    @Test
    void titleWithSeveralChangesCountsWhatIsDown() {
        ReportLine api = down("API", Change.WENT_DOWN, 503, null);
        ReportLine site = up("Site", Change.CAME_BACK, Duration.ofMinutes(30));

        assertThat(en(site, api).title()).isEqualTo("Pack — 1 down · check of 06:00");
        assertThat(pt(site, api).title()).isEqualTo("Pack — 1 fora do ar · checagem das 06:00");
        assertThat(pt(site, up("API", Change.CAME_BACK, Duration.ofMinutes(5))).title())
                .isEqualTo("Pack — tudo no ar · checagem das 06:00");
    }

    @Test
    void neutralTitles() {
        assertThat(en(up("Site"), up("API")).title()).isEqualTo("Pack — all up · check of 06:00");
        assertThat(pt(up("Site"), up("API")).title()).isEqualTo("Pack — tudo no ar · checagem das 06:00");

        ReportLine stillDown = down("API", Change.NONE, 503, null);
        assertThat(en(up("Site"), stillDown).title()).isEqualTo("Pack — 1 down · check of 06:00");
        assertThat(pt(up("Site"), stillDown).title()).isEqualTo("Pack — 1 fora do ar · checagem das 06:00");
    }

    @Test
    void slotTimeIsInTheReportZone() {
        Report tokyo = new Report("Pack", SLOT, ZoneId.of("Asia/Tokyo"), Locale.ENGLISH, List.of(up("Site")));

        assertThat(text.report(tokyo, DASHBOARD).title()).isEqualTo("Pack — all up · check of 18:00");
    }

    @Test
    void linesGoChangedThenDownThenUp() {
        Notice n = en(up("Site"), down("Queue", Change.NONE, 503, null), up("Cache"),
                down("API", Change.WENT_DOWN, 503, null));

        assertThat(n.lines()).hasSize(5);
        assertThat(n.lines().get(0)).startsWith("✕ API");
        assertThat(n.lines().get(1)).startsWith("✕ Queue");
        assertThat(n.lines().get(2)).startsWith("✓ Site");
        assertThat(n.lines().get(3)).startsWith("✓ Cache");
        assertThat(n.lines().get(4)).isEqualTo("Dashboard: https://ward.test");
    }

    @Test
    void downLineHasTheReasonAndWhenItStarted() {
        assertThat(en(down("API", Change.WENT_DOWN, 503, null)).lines().getFirst())
                .isEqualTo("✕ API · https://8.8.4.4/API · HTTP 503 · down since Nov 21, 05:00");
        assertThat(pt(down("API", Change.WENT_DOWN, null, "timed out")).lines().getFirst())
                .isEqualTo("✕ API · https://8.8.4.4/API · tempo esgotado · fora desde 21/11 05:00");
    }

    @Test
    void unknownReasonGoesOutAsItIs() {
        assertThat(pt(down("API", Change.WENT_DOWN, null, "Connection reset by peer")).lines().getFirst())
                .contains("Connection reset by peer");
    }

    @Test
    void upLines() {
        assertThat(en(up("Site")).lines().getFirst()).isEqualTo("✓ Site · 200 · 180 ms");
        assertThat(en(up("API", Change.CAME_BACK, Duration.ofHours(2))).lines().getFirst())
                .isEqualTo("✓ API · 200 · 180 ms · was down for 2 h 0 min");
        assertThat(pt(up("API", Change.CAME_BACK, Duration.ofHours(2))).lines().getFirst())
                .isEqualTo("✓ API · 200 · 180 ms · ficou fora por 2 h 0 min");
        assertThat(pt(up("Site")).lines().getLast()).isEqualTo("Painel: https://ward.test");
    }

    @Test
    void tone() {
        assertThat(en(up("Site"), down("API", Change.NONE, 503, null)).tone()).isEqualTo(Notice.Tone.BAD);
        assertThat(en(up("Site"), up("API", Change.CAME_BACK, Duration.ofMinutes(5))).tone())
                .isEqualTo(Notice.Tone.GOOD);
        assertThat(text.test("Pack", Locale.ENGLISH, DASHBOARD).tone()).isEqualTo(Notice.Tone.INFO);
    }

    @Test
    void testMessage() {
        Notice en = text.test("Pack", Locale.ENGLISH, DASHBOARD);
        Notice pt = text.test("Pack", Languages.PT_BR, DASHBOARD);

        assertThat(en.title()).isEqualTo("Alert test — Pack");
        assertThat(en.lines()).containsExactly("This is a test from Ward. If it arrived, the channel works.",
                "Dashboard: https://ward.test");
        assertThat(pt.title()).isEqualTo("Teste de alerta — Pack");
    }

    @Test
    void withoutLocaleItIsEnglish() {
        assertThat(text.report(report(null, up("Site")), DASHBOARD).title())
                .isEqualTo("Pack — all up · check of 06:00");
    }

    @Test
    void reportChangedWhenAnyLineChanged() {
        assertThat(report(Locale.ENGLISH, up("Site")).changed()).isFalse();
        assertThat(report(Locale.ENGLISH, up("Site"), down("API", Change.WENT_DOWN, 503, null)).changed()).isTrue();
    }
}
