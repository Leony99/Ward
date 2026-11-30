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

// The report text in each language: the title, the lines, the details and the dates. Like the dashboard: one line per
// provider, with the icon of its worst status ("⚠ Cloudflare"), and under it, indented, each product with news or a
// problem ("Cloudflare Workers · <detail>").
class AlertTextTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Instant SLOT = Instant.parse("2026-11-21T09:00:00Z");        // 06:00 in São Paulo
    private static final Instant DOWN_SINCE = Instant.parse("2026-11-21T08:00:00Z");  // 05:00 in São Paulo
    private static final String DASHBOARD = "https://ward.test";

    private final AlertText text = new AlertText(TestMessages.messageSource());

    private static final String I = AlertText.INDENT;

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

        // nothing down, no warning: the title is only the project and the time
        assertThat(en(api).title()).isEqualTo("Shop · check of 06:00");
        assertThat(pt(api).title()).isEqualTo("Shop · checagem das 06:00");
    }

    @Test
    void titleWithSeveralChangesCountsWhatIsDown() {
        ReportLine api = down("API", Change.WENT_DOWN, HTTP_503);
        ReportLine site = up("Site", Change.CAME_BACK, Duration.ofMinutes(30));

        assertThat(en(site, api).title()).isEqualTo("Shop — 1 down · check of 06:00");
        assertThat(pt(site, api).title()).isEqualTo("Shop — 1 fora do ar · checagem das 06:00");
        assertThat(pt(site, up("API", Change.CAME_BACK, Duration.ofMinutes(5))).title())
                .isEqualTo("Shop · checagem das 06:00");
    }

    @Test
    void neutralTitles() {
        assertThat(en(up("Site"), up("API")).title()).isEqualTo("Shop · check of 06:00");
        assertThat(pt(up("Site"), up("API")).title()).isEqualTo("Shop · checagem das 06:00");

        ReportLine stillDown = down("API", Change.NONE, HTTP_503);
        assertThat(en(up("Site"), stillDown).title()).isEqualTo("Shop — 1 down · check of 06:00");
        assertThat(pt(up("Site"), stillDown).title()).isEqualTo("Shop — 1 fora do ar · checagem das 06:00");
    }

    @Test
    void slotTimeIsInTheReportZone() {
        Report tokyo = new Report("Shop", SLOT, ZoneId.of("Asia/Tokyo"), Locale.ENGLISH, List.of(up("Site")));

        assertThat(text.report(tokyo, DASHBOARD).title()).isEqualTo("Shop · check of 18:00");
    }

    private static ReportLine at(String provider, String product, ProductStatus status, Change change, Detail detail) {
        return new ReportLine(product, provider, status, detail, status == ProductStatus.DOWN ? DOWN_SINCE : null, change,
                change == Change.CAME_BACK ? Duration.ofHours(2) : null);
    }

    @Test
    void aProviderWithEverythingUpIsOneLine() {
        Notice n = en(up("Cloud Run"), up("Cloud Scheduler"), up("Secret Manager"));

        assertThat(n.lines()).containsExactly("✓ Google Cloud", "", "Dashboard: https://ward.test");
    }

    @Test
    void aProductWithAProblemIsNamedAfterItsProviderAndTheOthersAreNot() {
        Notice n = en(at("Cloudflare", "Cloudflare Workers", ProductStatus.WARNING, Change.NONE, NOTICE),
                at("Cloudflare", "Cloudflare Pages", ProductStatus.UP, Change.NONE, null),
                up("Cloud Run"), up("Cloud Scheduler"));

        assertThat(n.lines()).containsExactly(
                "⚠ Cloudflare",
                I + "Cloudflare Workers · notice from the provider: slow deploys",
                "✓ Google Cloud",
                "",
                "Dashboard: https://ward.test");
    }

    @Test
    void providersKeepTheBoxOrderAndListTheirProductsChangedThenDownThenWarning() {
        Notice n = en(at("Cloudflare", "Workers", ProductStatus.UP, Change.NONE, null),
                at("Neon", "Neon Postgres", ProductStatus.UP, Change.NONE, null),
                warning("Jobs", Change.NONE, NOTICE),
                down("Queue", Change.NONE, HTTP_503),
                down("API", Change.WENT_DOWN, HTTP_503));

        assertThat(n.lines()).hasSize(8);
        assertThat(n.lines().get(0)).isEqualTo("✓ Cloudflare");
        assertThat(n.lines().get(1)).isEqualTo("✓ Neon");
        assertThat(n.lines().get(2)).isEqualTo("✕ Google Cloud");
        assertThat(n.lines().get(3)).startsWith(I + "API · HTTP 503");
        assertThat(n.lines().get(4)).startsWith(I + "Queue · HTTP 503");
        assertThat(n.lines().get(5)).startsWith(I + "Jobs · notice");
        // a blank line sets the dashboard link apart
        assertThat(n.lines().get(6)).isEmpty();
        assertThat(n.lines().get(7)).isEqualTo("Dashboard: https://ward.test");
    }

    @Test
    void theProviderLineTakesTheIconOfItsWorstProduct() {
        assertThat(en(warning("Jobs", Change.NONE, NOTICE), down("API", Change.NONE, HTTP_503)).lines().getFirst())
                .isEqualTo("✕ Google Cloud");
        assertThat(en(up("Site"), warning("Jobs", Change.NONE, NOTICE)).lines().getFirst()).isEqualTo("⚠ Google Cloud");
        assertThat(en(up("Site"), up("API", Change.CAME_BACK, Duration.ofHours(2))).lines().getFirst())
                .isEqualTo("✓ Google Cloud");
    }

    @Test
    void theIndentIsMadeOfSpacesDiscordKeeps() {
        assertThat(I).isNotBlank().matches("\u00A0+");
    }

    @Test
    void aProductThatCameBackIsNamedOnceAndItsProviderIsNotRepeated() {
        Notice n = en(up("API", Change.CAME_BACK, Duration.ofHours(2)), up("Site"));

        assertThat(n.lines()).containsExactly("✓ Google Cloud", I + "API · was down for 2 h 0 min", "", "Dashboard: https://ward.test");
    }

    @Test
    void downLineHasTheProviderTheDetailAndWhenItStarted() {
        assertThat(en(down("Google Cloud Run", Change.WENT_DOWN, HTTP_503)).lines())
                .startsWith("✕ Google Cloud", I + "Google Cloud Run · HTTP 503 · down since Nov 21, 05:00");
        assertThat(pt(down("Google Cloud Run", Change.WENT_DOWN, HTTP_503)).lines())
                .startsWith("✕ Google Cloud", I + "Google Cloud Run · HTTP 503 · fora desde 21/11 05:00");
        assertThat(en(down("Google Cloud Run", Change.WENT_DOWN, null)).lines().get(1))
                .isEqualTo(I + "Google Cloud Run · down since Nov 21, 05:00");
    }

    @Test
    void anUnknownDetailKeyGoesOutAsItIs() {
        assertThat(pt(down("API", Change.WENT_DOWN, Detail.of("detail.nope"))).lines().get(1))
                .contains("detail.nope");
    }

    @Test
    void upLines() {
        assertThat(en(up("Site")).lines().getFirst()).isEqualTo("✓ Google Cloud");
        assertThat(en(up("API", Change.CAME_BACK, Duration.ofHours(2))).lines())
                .startsWith("✓ Google Cloud", I + "API · was down for 2 h 0 min");
        assertThat(pt(up("API", Change.CAME_BACK, Duration.ofHours(2))).lines())
                .startsWith("✓ Google Cloud", I + "API · ficou fora por 2 h 0 min");
        assertThat(pt(up("Site")).lines().getLast()).isEqualTo("Painel: https://ward.test");
    }

    private static ReportLine warning(String name, Change change, Detail detail) {
        return new ReportLine(name, "Google Cloud", ProductStatus.WARNING, detail, null, change, null);
    }

    private static final Detail NOTICE = Detail.of("detail.provider-notice", "slow deploys");

    @Test
    void warningLine() {
        assertThat(en(warning("Google Cloud Run", Change.WARNED, NOTICE)).lines())
                .startsWith("⚠ Google Cloud", I + "Google Cloud Run · notice from the provider: slow deploys");
        assertThat(pt(warning("Google Cloud Run", Change.WARNED, NOTICE)).lines())
                .startsWith("⚠ Google Cloud", I + "Google Cloud Run · aviso do provedor: slow deploys");
    }

    @Test
    void titleWhenOneProductGotOrLostAWarning() {
        assertThat(en(warning("Cloud Run", Change.WARNED, NOTICE)).title())
                .isEqualTo("Shop — Cloud Run has a warning · check of 06:00");
        assertThat(pt(warning("Cloud Run", Change.WARNED, NOTICE)).title())
                .isEqualTo("Shop — Cloud Run com aviso · checagem das 06:00");
        assertThat(en(up("Cloud Run", Change.CLEARED, null)).title()).isEqualTo("Shop · check of 06:00");
        assertThat(en(up("Cloud Run", Change.CLEARED, null)).lines())
                .startsWith("✓ Google Cloud", I + "Cloud Run · warning cleared");
        assertThat(pt(up("Cloud Run", Change.CLEARED, null)).lines())
                .startsWith("✓ Google Cloud", I + "Cloud Run · aviso resolvido");
    }

    @Test
    void titleCountsWarningsWhenNothingIsDown() {
        ReportLine run = warning("Cloud Run", Change.WARNED, NOTICE);
        ReportLine jobs = warning("Cloud Scheduler", Change.WARNED, NOTICE);

        assertThat(en(run, jobs).title()).isEqualTo("Shop — 2 warnings · check of 06:00");
        assertThat(pt(run, jobs).title()).isEqualTo("Shop — 2 avisos · checagem das 06:00");
        // one: singular
        ReportLine still = warning("Cloud Run", Change.NONE, NOTICE);
        assertThat(en(still, up("Site")).title()).isEqualTo("Shop — 1 warning · check of 06:00");
        assertThat(pt(still, up("Site")).title()).isEqualTo("Shop — 1 aviso · checagem das 06:00");
        assertThat(en(run, down("API", Change.WENT_DOWN, HTTP_503)).title()).isEqualTo("Shop — 1 down · check of 06:00");
    }

    @Test
    void linesGoDownThenWarningThenUp() {
        Notice n = en(up("Site"), warning("Jobs", Change.NONE, NOTICE), down("API", Change.NONE, HTTP_503));

        assertThat(n.lines().get(0)).isEqualTo("✕ Google Cloud");
        assertThat(n.lines().get(1)).startsWith(I + "API");
        assertThat(n.lines().get(2)).startsWith(I + "Jobs");
        assertThat(n.lines().get(3)).isEmpty();
        assertThat(n.lines().get(4)).isEqualTo("Dashboard: https://ward.test");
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
        assertThat(en.lines()).startsWith("✕ Google Cloud", I + "could not read the provider: permission denied");
        // its products keep their last status, but it is not also said to be all up
        assertThat(en.lines()).doesNotContain("✓ Google Cloud");
        assertThat(en.tone()).isEqualTo(Notice.Tone.BAD);
        assertThat(pt.title()).isEqualTo("Shop — Google Cloud sem acesso · checagem das 06:00");
        assertThat(pt.lines()).startsWith("✕ Google Cloud", I + "não foi possível ler o provedor: permission denied");
    }

    @Test
    void aProviderThatCanBeReadAgain() {
        UnreachableLine line = new UnreachableLine("Google Cloud", null, Change.CAME_BACK);

        assertThat(withUnreachable(Locale.ENGLISH, line).title()).isEqualTo("Shop · check of 06:00");
        assertThat(withUnreachable(Locale.ENGLISH, line).lines()).startsWith("✓ Google Cloud", I + "can be read again");
        assertThat(withUnreachable(Languages.PT_BR, line).lines()).startsWith("✓ Google Cloud", I + "com acesso de novo");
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
        assertThat(en.lines()).containsExactly("This is a test from Ward. If it arrived, the channel works.", "",
                "Dashboard: https://ward.test");
        assertThat(pt.title()).isEqualTo("Teste de alerta — Shop");
    }

    @Test
    void withoutLocaleItIsEnglish() {
        assertThat(text.report(report(null, up("Site")), DASHBOARD).title()).isEqualTo("Shop · check of 06:00");
    }

    @Test
    void reportChangedWhenAnyLineChanged() {
        assertThat(report(Locale.ENGLISH, up("Site")).changed()).isFalse();
        assertThat(report(Locale.ENGLISH, up("Site"), down("API", Change.WENT_DOWN, HTTP_503)).changed()).isTrue();
    }
}
