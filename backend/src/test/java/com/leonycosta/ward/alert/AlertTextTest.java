package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.support.TestMessages;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

// The report text in each language: the title, the order of the lines, the details and the dates. One line per
// product: "<product> · <provider> · <detail>".
class AlertTextTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Instant SLOT = Instant.parse("2026-11-21T09:00:00Z");        // 06:00 in São Paulo
    private static final Instant DOWN_SINCE = Instant.parse("2026-11-21T08:00:00Z");  // 05:00 in São Paulo
    private static final String DASHBOARD = "https://ward.test";

    private final AlertText text = new AlertText(TestMessages.messageSource());

    private static final Detail HTTP_503 = Detail.of("detail.http-status", "503");

    private static ReportLine up(String name, Change change, Duration downFor) {
        return new ReportLine(name, "Google Cloud", ProductStatus.UP, null, null, change, downFor);
    }

    private static ReportLine up(String name) {
        return up(name, Change.NONE, null);
    }

    private static ReportLine down(String name, Change change, Detail detail) {
        return new ReportLine(name, "Google Cloud", ProductStatus.DOWN, detail, DOWN_SINCE, change, null);
    }

    private static Report report(Locale locale, ReportLine... lines) {
        return new Report("Shop", SLOT, SAO_PAULO, locale, List.of(lines));
    }

    private Notice en(ReportLine... lines) {
        return text.report(report(Locale.ENGLISH, lines), DASHBOARD);
    }

    private Notice pt(ReportLine... lines) {
        return text.report(report(Languages.PT_BR, lines), DASHBOARD);
    }

    @Test
    void titleWhenOneComponentWentDown() {
        ReportLine api = down("API", Change.WENT_DOWN, HTTP_503);

        assertThat(en(up("Site"), api).title()).isEqualTo("Shop — API is down · check of 06:00");
        assertThat(pt(up("Site"), api).title()).isEqualTo("Shop — API fora do ar · checagem das 06:00");
    }

    @Test
    void titleWhenOneComponentCameBack() {
        ReportLine api = up("API", Change.CAME_BACK, Duration.ofHours(2));

        assertThat(en(api).title()).isEqualTo("Shop — API is up · check of 06:00");
        assertThat(pt(api).title()).isEqualTo("Shop — API no ar · checagem das 06:00");
    }

    @Test
    void titleWithSeveralChangesCountsWhatIsDown() {
        ReportLine api = down("API", Change.WENT_DOWN, HTTP_503);
        ReportLine site = up("Site", Change.CAME_BACK, Duration.ofMinutes(30));

        assertThat(en(site, api).title()).isEqualTo("Shop — 1 down · check of 06:00");
        assertThat(pt(site, api).title()).isEqualTo("Shop — 1 fora do ar · checagem das 06:00");
        assertThat(pt(site, up("API", Change.CAME_BACK, Duration.ofMinutes(5))).title())
                .isEqualTo("Shop — tudo no ar · checagem das 06:00");
    }

    @Test
    void neutralTitles() {
        assertThat(en(up("Site"), up("API")).title()).isEqualTo("Shop — all up · check of 06:00");
        assertThat(pt(up("Site"), up("API")).title()).isEqualTo("Shop — tudo no ar · checagem das 06:00");

        ReportLine stillDown = down("API", Change.NONE, HTTP_503);
        assertThat(en(up("Site"), stillDown).title()).isEqualTo("Shop — 1 down · check of 06:00");
        assertThat(pt(up("Site"), stillDown).title()).isEqualTo("Shop — 1 fora do ar · checagem das 06:00");
    }

    @Test
    void slotTimeIsInTheReportZone() {
        Report tokyo = new Report("Shop", SLOT, ZoneId.of("Asia/Tokyo"), Locale.ENGLISH, List.of(up("Site")));

        assertThat(text.report(tokyo, DASHBOARD).title()).isEqualTo("Shop — all up · check of 18:00");
    }

    @Test
    void linesGoChangedThenDownThenUp() {
        Notice n = en(up("Site"), down("Queue", Change.NONE, HTTP_503), up("Cache"),
                down("API", Change.WENT_DOWN, HTTP_503));

        assertThat(n.lines()).hasSize(5);
        assertThat(n.lines().get(0)).startsWith("✕ API");
        assertThat(n.lines().get(1)).startsWith("✕ Queue");
        assertThat(n.lines().get(2)).startsWith("✓ Site");
        assertThat(n.lines().get(3)).startsWith("✓ Cache");
        assertThat(n.lines().get(4)).isEqualTo("Dashboard: https://ward.test");
    }

    @Test
    void downLineHasTheProviderTheDetailAndWhenItStarted() {
        assertThat(en(down("Google Cloud Run", Change.WENT_DOWN, HTTP_503)).lines().getFirst())
                .isEqualTo("✕ Google Cloud Run · Google Cloud · HTTP 503 · down since Nov 21, 05:00");
        assertThat(pt(down("Google Cloud Run", Change.WENT_DOWN, HTTP_503)).lines().getFirst())
                .isEqualTo("✕ Google Cloud Run · Google Cloud · HTTP 503 · fora desde 21/11 05:00");
        assertThat(en(down("Google Cloud Run", Change.WENT_DOWN, null)).lines().getFirst())
                .isEqualTo("✕ Google Cloud Run · Google Cloud · down since Nov 21, 05:00");
    }

    @Test
    void anUnknownDetailKeyGoesOutAsItIs() {
        assertThat(pt(down("API", Change.WENT_DOWN, Detail.of("detail.nope"))).lines().getFirst())
                .contains("detail.nope");
    }

    @Test
    void upLines() {
        assertThat(en(up("Site")).lines().getFirst()).isEqualTo("✓ Site · Google Cloud");
        assertThat(en(up("API", Change.CAME_BACK, Duration.ofHours(2))).lines().getFirst())
                .isEqualTo("✓ API · Google Cloud · was down for 2 h 0 min");
        assertThat(pt(up("API", Change.CAME_BACK, Duration.ofHours(2))).lines().getFirst())
                .isEqualTo("✓ API · Google Cloud · ficou fora por 2 h 0 min");
        assertThat(pt(up("Site")).lines().getLast()).isEqualTo("Painel: https://ward.test");
    }

    private static ReportLine warning(String name, Change change, Detail detail) {
        return new ReportLine(name, "Google Cloud", ProductStatus.WARNING, detail, null, change, null);
    }

    private static final Detail NOTICE = Detail.of("detail.provider-notice", "slow deploys");

    @Test
    void warningLine() {
        assertThat(en(warning("Google Cloud Run", Change.WARNED, NOTICE)).lines().getFirst())
                .isEqualTo("⚠ Google Cloud Run · Google Cloud · notice from the provider: slow deploys");
        assertThat(pt(warning("Google Cloud Run", Change.WARNED, NOTICE)).lines().getFirst())
                .isEqualTo("⚠ Google Cloud Run · Google Cloud · aviso do provedor: slow deploys");
    }

    @Test
    void titleWhenOneProductGotOrLostAWarning() {
        assertThat(en(warning("Cloud Run", Change.WARNED, NOTICE)).title())
                .isEqualTo("Shop — Cloud Run has a warning · check of 06:00");
        assertThat(pt(warning("Cloud Run", Change.WARNED, NOTICE)).title())
                .isEqualTo("Shop — Cloud Run com aviso · checagem das 06:00");
        assertThat(en(up("Cloud Run", Change.CLEARED, null)).title())
                .isEqualTo("Shop — Cloud Run: warning cleared · check of 06:00");
        assertThat(pt(up("Cloud Run", Change.CLEARED, null)).title())
                .isEqualTo("Shop — Cloud Run: aviso resolvido · checagem das 06:00");
    }

    @Test
    void titleCountsWarningsWhenNothingIsDown() {
        ReportLine run = warning("Cloud Run", Change.WARNED, NOTICE);
        ReportLine jobs = warning("Cloud Scheduler", Change.WARNED, NOTICE);

        assertThat(en(run, jobs).title()).isEqualTo("Shop — 2 warnings · check of 06:00");
        assertThat(pt(run, jobs).title()).isEqualTo("Shop — 2 avisos · checagem das 06:00");
        assertThat(en(run, down("API", Change.WENT_DOWN, HTTP_503)).title()).isEqualTo("Shop — 1 down · check of 06:00");
    }

    @Test
    void linesGoDownThenWarningThenUp() {
        Notice n = en(up("Site"), warning("Jobs", Change.NONE, NOTICE), down("API", Change.NONE, HTTP_503));

        assertThat(n.lines().get(0)).startsWith("✕ API");
        assertThat(n.lines().get(1)).startsWith("⚠ Jobs");
        assertThat(n.lines().get(2)).startsWith("✓ Site");
    }

    @Test
    void aReportWithWarningsAndNothingDownHasTheWarningTone() {
        assertThat(en(up("Site"), warning("Jobs", Change.WARNED, NOTICE)).tone()).isEqualTo(Notice.Tone.WARN);
    }

    private Notice withUnreachable(Locale locale, UnreachableLine line, ReportLine... lines) {
        return text.report(new Report("Shop", SLOT, SAO_PAULO, locale, List.of(lines), List.of(line)), DASHBOARD);
    }

    @Test
    void aProviderThatCouldNotBeRead() {
        UnreachableLine line = new UnreachableLine("Google Cloud",
                Detail.of("detail.provider-error", "permission denied"), Change.WENT_DOWN);

        Notice en = withUnreachable(Locale.ENGLISH, line, up("Cloud Scheduler"));
        Notice pt = withUnreachable(Languages.PT_BR, line, up("Cloud Scheduler"));

        assertThat(en.title()).isEqualTo("Shop — Google Cloud could not be read · check of 06:00");
        assertThat(en.lines().getFirst()).isEqualTo("✕ Google Cloud · could not read the provider: permission denied");
        assertThat(en.tone()).isEqualTo(Notice.Tone.BAD);
        assertThat(pt.title()).isEqualTo("Shop — Google Cloud sem acesso · checagem das 06:00");
        assertThat(pt.lines().getFirst()).isEqualTo("✕ Google Cloud · não foi possível ler o provedor: permission denied");
    }

    @Test
    void aProviderThatCanBeReadAgain() {
        UnreachableLine line = new UnreachableLine("Google Cloud", null, Change.CAME_BACK);

        assertThat(withUnreachable(Locale.ENGLISH, line).title())
                .isEqualTo("Shop — Google Cloud can be read again · check of 06:00");
        assertThat(withUnreachable(Locale.ENGLISH, line).lines().getFirst()).isEqualTo("✓ Google Cloud · can be read again");
        assertThat(withUnreachable(Languages.PT_BR, line).title())
                .isEqualTo("Shop — Google Cloud com acesso de novo · checagem das 06:00");
        assertThat(withUnreachable(Locale.ENGLISH, line).tone()).isEqualTo(Notice.Tone.GOOD);
    }

    @Test
    void tone() {
        assertThat(en(up("Site"), down("API", Change.NONE, HTTP_503)).tone()).isEqualTo(Notice.Tone.BAD);
        assertThat(en(up("Site"), up("API", Change.CAME_BACK, Duration.ofMinutes(5))).tone())
                .isEqualTo(Notice.Tone.GOOD);
        assertThat(text.test("Shop", Locale.ENGLISH, DASHBOARD).tone()).isEqualTo(Notice.Tone.INFO);
    }

    @Test
    void testMessage() {
        Notice en = text.test("Shop", Locale.ENGLISH, DASHBOARD);
        Notice pt = text.test("Shop", Languages.PT_BR, DASHBOARD);

        assertThat(en.title()).isEqualTo("Alert test — Shop");
        assertThat(en.lines()).containsExactly("This is a test from Ward. If it arrived, the channel works.",
                "Dashboard: https://ward.test");
        assertThat(pt.title()).isEqualTo("Teste de alerta — Shop");
    }

    @Test
    void withoutLocaleItIsEnglish() {
        assertThat(text.report(report(null, up("Site")), DASHBOARD).title())
                .isEqualTo("Shop — all up · check of 06:00");
    }

    @Test
    void reportChangedWhenAnyLineChanged() {
        assertThat(report(Locale.ENGLISH, up("Site")).changed()).isFalse();
        assertThat(report(Locale.ENGLISH, up("Site"), down("API", Change.WENT_DOWN, HTTP_503)).changed()).isTrue();
    }
}
