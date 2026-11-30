package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertChannelRepository;
import com.leonycosta.ward.alert.AlertText;
import com.leonycosta.ward.alert.ChannelType;
import com.leonycosta.ward.alert.DeliveryFailedException;
import com.leonycosta.ward.alert.DiscordNotifier;
import com.leonycosta.ward.alert.EmailNotifier;
import com.leonycosta.ward.alert.Notice;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.FakeProvider;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

// The whole tick on products: picks the due projects, inspects their providers (once more after a "down" or a
// failure), keeps the stored products in line, decides by the rule, records only the changes and sends one report
// per project. The providers are the fake ones of the tests: each test says what its project's provider answers.
//
// The test projects are checked every 60 min: nextHour() moves the clock to the next whole hour (a slot for all of
// them) and ticks; tick() moves it 5 min, off any slot. The clock only moves forward, across all the tests here.
@TestPropertySource(properties = {"ward.check.retry-delay=50ms", "ward.check.per-provider-timeout=2s"})
class CheckServiceTest extends IntegrationTest {

    private static final String WEBHOOK = "https://discord.com/api/webhooks/1/test";
    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    // 10 min past a whole hour, so the first tick is never on a slot by accident
    private static final AtomicReference<Instant> NOW =
            new AtomicReference<>(Instant.now().truncatedTo(ChronoUnit.HOURS).plus(Duration.ofMinutes(10)));

    @MockitoBean
    DiscordNotifier discord;

    @MockitoBean
    EmailNotifier email;

    @MockitoBean
    Clock clock;

    // the real repositories, but ones a test can make fail (database down)
    @MockitoSpyBean
    StatusEventRepository storedEvents;

    @MockitoSpyBean
    AlertChannelRepository storedChannels;

    @Autowired
    CheckService service;

    @Autowired
    CurrentState state;

    @Autowired
    JdbcTemplate jdbc;

    // the two fake providers (see TestcontainersConfig), by bean name
    @Autowired
    FakeProvider fakeProvider;

    @Autowired
    FakeProvider otherFakeProvider;

    @BeforeEach
    void prepare() {
        when(clock.instant()).thenAnswer(i -> NOW.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(discord.type()).thenReturn(ChannelType.DISCORD);
        when(email.type()).thenReturn(ChannelType.EMAIL);
    }

    // ------------------------------------------------------------------ answers

    private static ProductReport run(ProductStatus status) {
        return new ProductReport("cloud-run", "Google Cloud Run", List.of("shop-api"), status,
                status.down() ? Detail.of("detail.http-status", "503") : null);
    }

    private static ProductReport product(String key, String name, ProductStatus status) {
        return new ProductReport(key, name, List.of(), status, null);
    }

    private static Supplier<Inspection> finds(ProductReport... products) {
        return () -> new Inspection(List.of(products));
    }

    private void answer(Scenario c, Supplier<Inspection> answer) {
        fakeProvider.answer(UUID.fromString(c.projectId()), answer);
    }

    // ------------------------------------------------------------------ time

    // A tick 5 minutes later, never on a whole hour: runs only the saved and the warming-up projects
    private int tick() {
        NOW.updateAndGet(t -> {
            Instant next = t.plus(Duration.ofMinutes(5));
            return next.truncatedTo(ChronoUnit.HOURS).equals(next) ? next.plus(Duration.ofMinutes(5)) : next;
        });
        return ran(service.tick());
    }

    // The next whole hour: a slot for every test project
    private int nextHour() {
        NOW.updateAndGet(t -> t.truncatedTo(ChronoUnit.HOURS).plus(Duration.ofHours(1)));
        return ran(service.tick());
    }

    private static int ran(OptionalInt result) {
        assertThat(result).as("the tick ran").isPresent();
        return result.getAsInt();
    }

    // ------------------------------------------------------------------ scenario

    private record Scenario(UUID user, String projectId, String name) {
    }

    // A project with the "fake" provider (Google Cloud Run up) and Discord turned on. Nothing has run yet.
    private Scenario projectWithDiscord(String... providers) {
        UUID user = newUser();
        String name = "Project " + unique();
        List<String> keys = providers.length == 0 ? List.of("fake") : List.of(providers);
        ApiResponse r = post("/api/projects", body("schedule", defaultSchedule(), "name", name, "description", null,
                "providers", providers(keys)), asUser(user)).expect(201);
        String projectId = r.str("$.id");
        fakeProvider.answer(UUID.fromString(projectId), finds(run(ProductStatus.UP)));
        put("/api/projects/" + projectId + "/channels",
                List.of(body("type", "DISCORD", "active", true, "target", WEBHOOK)), asUser(user)).expect(200);
        return new Scenario(user, projectId, name);
    }

    // A project that already had its first run (up, nothing reported)
    private Scenario watchedProject() {
        Scenario c = projectWithDiscord();
        tick();
        assertThat(discordReceived(c.name())).isEmpty();
        assertThat(statusOf(c, "cloud-run")).isEqualTo(ProductStatus.UP);
        return c;
    }

    private UUID productId(Scenario c, String product) {
        List<String> ids = jdbc.queryForList("select pp.id::text from provider_product pp join project_provider c "
                + "on c.id = pp.project_provider_id where c.project_id = ?::uuid and pp.product = ?", String.class,
                c.projectId(), product);
        return ids.isEmpty() ? null : UUID.fromString(ids.getFirst());
    }

    private ProductStatus statusOf(Scenario c, String product) {
        UUID id = productId(c, product);
        return id == null ? null : state.of(id).map(ProductState::status).orElse(null);
    }

    // reports Discord received about this project
    private List<Notice> discordReceived(String project) {
        return messages(discord, project);
    }

    private static List<Notice> messages(Object notifier, String project) {
        return mockingDetails(notifier).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("send"))
                .map(i -> (Notice) i.getArgument(1))
                .filter(m -> m.title().startsWith(project + " — ") || m.title().startsWith(project + " · "))
                .toList();
    }

    private int events(Scenario c, String product, String status) {
        return jdbc.queryForObject("select count(*) from status_event where product_id = ?::uuid and status = ?",
                Integer.class, productId(c, product).toString(), status);
    }

    private int events(Scenario c, String product) {
        return jdbc.queryForObject("select count(*) from status_event where product_id = ?::uuid", Integer.class,
                productId(c, product).toString());
    }

    // ------------------------------------------------------------------ retry and the rule

    @Test
    void aBackgroundProductReachesTheScreenMarkedAndNeverDown() {
        Scenario c = projectWithDiscord();
        answer(c, finds(run(ProductStatus.UP), new ProductReport("cloud-logging", "Cloud Logging", List.of("_Default"),
                ProductStatus.DOWN, Detail.of("detail.provider-incident", "Logging is failing"), true)));
        tick();

        ApiResponse r = get("/api/projects", asUser(c.user())).expect(200);
        String logging = "$.projects[0].providers[0].products[?(@.product == 'cloud-logging')]";
        assertThat(r.list(logging + ".background")).containsExactly("true");
        assertThat(r.list(logging + ".status")).containsExactly("WARNING");
        assertThat(r.list("$.projects[0].providers[0].products[?(@.product == 'cloud-run')].background")).containsExactly("false");
    }

    @Test
    void aDownAnswerIsAskedOnceMoreAndABlipIsNotReported() {
        Scenario c = watchedProject();
        AtomicInteger calls = new AtomicInteger();
        answer(c, () -> new Inspection(List.of(
                run(calls.incrementAndGet() == 1 ? ProductStatus.DOWN : ProductStatus.UP))));

        nextHour();

        assertThat(calls.get()).isEqualTo(2);
        assertThat(statusOf(c, "cloud-run")).isEqualTo(ProductStatus.UP);
        assertThat(discordReceived(c.name())).isEmpty();
    }

    @Test
    void wentDownSendsOneReportAndRecordsDown() {
        Scenario c = watchedProject();
        answer(c, finds(run(ProductStatus.DOWN)));

        nextHour();

        assertThat(events(c, "cloud-run", "DOWN")).isEqualTo(1);
        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().title()).startsWith(c.name() + " — Google Cloud Run is down · check of ");
        assertThat(received.getFirst().lines().get(0)).isEqualTo("✕ Fake Cloud");
        assertThat(received.getFirst().lines().get(1)).startsWith(AlertText.INDENT + "Google Cloud Run · HTTP 503 · down since");
        assertThat(received.getFirst().tone()).isEqualTo(Notice.Tone.BAD);
    }

    @Test
    void stillDownSendsNothing() {
        Scenario c = watchedProject();
        answer(c, finds(run(ProductStatus.DOWN)));
        nextHour();

        nextHour();
        nextHour();

        assertThat(events(c, "cloud-run", "DOWN")).isEqualTo(1);
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void cameBackSendsReport() {
        Scenario c = watchedProject();
        answer(c, finds(run(ProductStatus.DOWN)));
        nextHour();

        answer(c, finds(run(ProductStatus.UP)));
        nextHour();

        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(2);
        assertThat(received.getLast().title()).startsWith(c.name() + " · check of ");
        assertThat(received.getLast().lines().get(1)).isEqualTo(AlertText.INDENT + "Google Cloud Run · was down for 1 h 0 min");
    }

    @Test
    void aNewProductThatIsAlreadyDownIsReportedRightAfterSaving() {
        Scenario c = projectWithDiscord();
        answer(c, finds(run(ProductStatus.DOWN)));

        tick();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("Google Cloud Run is down");
    }

    @Test
    void aWarningAndItsEndAreEachReportedOnce() {
        Scenario c = watchedProject();

        answer(c, finds(run(ProductStatus.WARNING)));
        nextHour();
        nextHour();
        answer(c, finds(run(ProductStatus.UP)));
        nextHour();

        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(2);
        assertThat(received.getFirst().title()).contains("Google Cloud Run has a warning");
        assertThat(received.getFirst().tone()).isEqualTo(Notice.Tone.WARN);
        assertThat(received.getLast().title()).startsWith(c.name() + " · check of ");
        assertThat(received.getLast().lines().get(1)).isEqualTo(AlertText.INDENT + "Google Cloud Run · warning cleared");
        assertThat(statusOf(c, "cloud-run")).isEqualTo(ProductStatus.UP);
    }

    @Test
    void alwaysSendsEveryScheduledRun() {
        Scenario c = watchedProject();
        put("/api/projects/" + c.projectId() + "/report-mode", body("reportMode", "ALWAYS"), asUser(c.user()))
                .expect(200);
        // the change of mode counts as "just saved": that run, without a change, sends nothing
        tick();
        assertThat(discordReceived(c.name())).isEmpty();

        nextHour();
        nextHour();

        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(2);
        assertThat(received.getFirst().title()).startsWith(c.name() + " · check of ");
        assertThat(received.getFirst().lines().getFirst()).isEqualTo("✓ Fake Cloud");
    }

    @Test
    void reportIsWrittenInTheOwnersSavedLanguage() {
        Scenario c = watchedProject();
        put("/api/me/locale", body("locale", "pt-BR"), asUser(c.user())).expect(200);
        answer(c, finds(run(ProductStatus.DOWN)));

        nextHour();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("Google Cloud Run fora do ar · checagem das ");
    }

    @Test
    void noChangeDoesNotTouchTheDatabase() {
        Scenario c = watchedProject();
        int afterTheFirst = events(c, "cloud-run");

        nextHour();
        nextHour();

        assertThat(afterTheFirst).isEqualTo(1);
        assertThat(events(c, "cloud-run")).isEqualTo(1);
    }

    @Test
    void aProjectWithoutProvidersIsNotChecked() {
        UUID user = newUser();
        post("/api/projects", body("schedule", defaultSchedule(), "name", "Empty", "description", null,
                "providers", List.of()), asUser(user)).expect(201);

        tick();

        assertThat(get("/api/projects", asUser(user)).str("$.projects[0].lastCheckAt")).isNull();
    }

    // ------------------------------------------------------------------ products come and go

    @Test
    void productsAppearAndDisappearWithTheProvider() {
        Scenario c = projectWithDiscord();
        answer(c, finds(run(ProductStatus.UP), product("scheduler", "Cloud Scheduler", ProductStatus.UP)));
        tick();
        UUID scheduler = productId(c, "scheduler");
        assertThat(scheduler).isNotNull();
        assertThat(get("/api/projects", asUser(c.user())).list("$.projects[0].providers[0].products[*].name"))
                .containsExactly("Google Cloud Run", "Cloud Scheduler");

        answer(c, finds(run(ProductStatus.UP)));
        nextHour();

        assertThat(productId(c, "scheduler")).isNull();
        assertThat(state.of(scheduler)).isEmpty();
        assertThat(discordReceived(c.name())).isEmpty();
    }

    @Test
    void theDashboardShowsTheResourcesAndTheStatusOfEachProduct() {
        Scenario c = watchedProject();

        ApiResponse r = get("/api/projects", asUser(c.user())).expect(200);

        assertThat(r.str("$.projects[0].providers[0].products[0].status")).isEqualTo("UP");
        assertThat(r.list("$.projects[0].providers[0].products[0].resources")).containsExactly("shop-api");
        assertThat(r.str("$.projects[0].providers[0].inspectedAt")).isNotNull();
    }

    @Test
    void oneProviderFailingDoesNotStopTheOther() {
        Scenario c = projectWithDiscord("fake", "fake-two");
        otherFakeProvider.answer(UUID.fromString(c.projectId()), finds(run(ProductStatus.UP)));
        tick();
        answer(c, () -> {
            throw new IllegalStateException("API down");
        });
        otherFakeProvider.answer(UUID.fromString(c.projectId()), finds(run(ProductStatus.DOWN)));

        nextHour();

        // the provider that could not be read comes first; the other one's product is reported as usual
        assertThat(discordReceived(c.name())).singleElement().extracting(Notice::lines).satisfies(lines -> {
            assertThat(lines.get(0)).isEqualTo("✕ Fake Cloud");
            assertThat(lines.get(1)).isEqualTo(AlertText.INDENT + "could not read the provider: API down");
            assertThat(lines.get(2)).isEqualTo("✕ Other Cloud");
            assertThat(lines.get(3)).startsWith(AlertText.INDENT + "Google Cloud Run");
        });
    }

    // ------------------------------------------------------------------ a provider that cannot be read

    @Test
    void aProviderThatCannotBeReadIsReportedOnceAndKeepsItsProducts() {
        Scenario c = watchedProject();
        answer(c, () -> {
            throw new IllegalStateException("permission denied");
        });

        nextHour();
        nextHour();

        List<Notice> received = discordReceived(c.name());
        assertThat(received).singleElement().satisfies(n -> {
            assertThat(n.title()).startsWith(c.name() + " — Fake Cloud could not be read · check of ");
            assertThat(n.lines()).startsWith("✕ Fake Cloud", AlertText.INDENT + "could not read the provider: permission denied");
            assertThat(n.tone()).isEqualTo(Notice.Tone.BAD);
        });
        ApiResponse r = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(r.str("$.projects[0].providers[0].unreachable")).isEqualTo("true");
        assertThat(r.str("$.projects[0].providers[0].error.code")).isEqualTo("detail.provider-error");
        assertThat(r.list("$.projects[0].providers[0].error.args")).containsExactly("permission denied");
        // its products keep the last status they had
        assertThat(r.str("$.projects[0].providers[0].products[0].status")).isEqualTo("UP");
    }

    @Test
    void aProviderThatCanBeReadAgainIsReportedOnce() {
        Scenario c = watchedProject();
        answer(c, () -> {
            throw new IllegalStateException("permission denied");
        });
        nextHour();

        answer(c, finds(run(ProductStatus.UP)));
        nextHour();
        nextHour();

        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(2);
        assertThat(received.getLast().title()).startsWith(c.name() + " · check of ");
        assertThat(received.getLast().lines()).startsWith("✓ Fake Cloud", AlertText.INDENT + "can be read again");
        assertThat(get("/api/projects", asUser(c.user())).str("$.projects[0].providers[0].unreachable"))
                .isEqualTo("false");
    }

    @Test
    void aProviderPastTheCeilingCountsAsNotRead() {
        Scenario c = watchedProject();
        answer(c, () -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new Inspection(List.of(run(ProductStatus.UP)));
        });

        nextHour();

        assertThat(get("/api/projects", asUser(c.user())).str("$.projects[0].providers[0].error.code"))
                .isEqualTo("detail.timed-out");
        // every test project runs on each whole hour: a provider left slow would slow down the other tests
        answer(c, finds(run(ProductStatus.UP)));
    }

    // ------------------------------------------------------------------ a provider that needs a key

    @Autowired
    com.leonycosta.ward.support.FakeKeyProvider fakeKeyProvider;

    @Test
    void theProviderReceivesTheDecryptedKey() {
        UUID user = newUser();
        String id = post("/api/projects", body("schedule", defaultSchedule(), "name", "Keyed " + unique(),
                "description", null, "providers", List.of(body("provider", "fake-key", "credentials", "good"))),
                asUser(user)).expect(201).str("$.id");

        tick();

        assertThat(fakeKeyProvider.received(UUID.fromString(id))).isEqualTo("good");
    }

    // ------------------------------------------------------------------ schedules

    @Test
    void aProjectOffItsSlotDoesNotRun() {
        Scenario c = watchedProject();
        AtomicInteger calls = new AtomicInteger();
        answer(c, () -> {
            calls.incrementAndGet();
            return new Inspection(List.of(run(ProductStatus.UP)));
        });

        tick();
        tick();

        assertThat(calls.get()).isZero();
    }

    @Test
    void changedScheduleIsUsedOnTheNextTick() {
        Scenario c = watchedProject();
        // every day at a time that is not the next hour
        String time = NOW.get().plus(Duration.ofHours(3)).atZone(SAO_PAULO).toLocalTime()
                .truncatedTo(ChronoUnit.HOURS).toString();
        put("/api/projects/" + c.projectId(), body("name", c.name(), "description", null,
                "providers", providers(List.of("fake")),
                "schedule", body("type", "DAILY", "intervalMinutes", null, "dailyTimes", List.of(time),
                        "timeZone", "America/Sao_Paulo")), asUser(c.user())).expect(200);
        tick();
        Instant lastRun = state.lastRun(UUID.fromString(c.projectId())).orElseThrow();

        nextHour();

        assertThat(state.lastRun(UUID.fromString(c.projectId()))).contains(lastRun);
    }

    @Test
    void dashboardShowsTheLastAndTheNextCheck() {
        Scenario c = projectWithDiscord();
        ApiResponse before = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(before.str("$.projects[0].lastCheckAt")).isNull();
        assertThat(before.list("$.projects[0].providers[0].products")).isEmpty();

        nextHour();

        ApiResponse after = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(Instant.parse(after.str("$.projects[0].lastCheckAt"))).isEqualTo(NOW.get());
        assertThat(Instant.parse(after.str("$.projects[0].nextCheckAt")))
                .isEqualTo(NOW.get().plus(Duration.ofHours(1)));
        assertThat(after.str("$.projects[0].providers[0].products[0].status")).isEqualTo("UP");
    }

    // ------------------------------------------------------------------ restarts and overlaps

    @Test
    void restartDuringOutageDoesNotRepeatTheDownReport() {
        Scenario c = watchedProject();
        UUID product = productId(c, "cloud-run");
        answer(c, finds(run(ProductStatus.DOWN)));
        // the outage was reported 30 min ago, before Ward restarted (memory empty): its DOWN is the last event
        jdbc.update("delete from status_event where product_id = ?::uuid", product.toString());
        jdbc.update("insert into status_event (id, product_id, status, occurred_at) values (?::uuid, ?::uuid, 'DOWN', ?)",
                UUID.randomUUID().toString(), product.toString(),
                Timestamp.from(NOW.get().minus(Duration.ofMinutes(30))));
        state.forget(List.of(product));

        nextHour();
        assertThat(discordReceived(c.name())).isEmpty();
        assertThat(statusOf(c, "cloud-run")).isEqualTo(ProductStatus.DOWN);

        answer(c, finds(run(ProductStatus.UP)));
        nextHour();

        assertThat(discordReceived(c.name())).singleElement().satisfies(n -> {
            assertThat(n.title()).startsWith(c.name() + " · check of ");
            assertThat(n.lines().get(1)).startsWith(AlertText.INDENT + "Google Cloud Run · was down for");
        });
    }

    @Test
    void overlappingTickIsIgnored() throws Exception {
        Scenario c = watchedProject();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        answer(c, () -> {
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new Inspection(List.of(run(ProductStatus.DOWN)));
        });
        NOW.updateAndGet(t -> t.truncatedTo(ChronoUnit.HOURS).plus(Duration.ofHours(1)));

        CompletableFuture<OptionalInt> first = CompletableFuture.supplyAsync(service::tick);
        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(service.tick()).isEmpty();
        } finally {
            release.countDown();
        }
        assertThat(first.get(10, TimeUnit.SECONDS)).isPresent();
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    // ------------------------------------------------------------------ checking now (the card's button)

    private ApiResponse checkNow(Scenario c) {
        return post("/api/projects/" + c.projectId() + "/check", null, asUser(c.user()));
    }

    @Test
    void checkNowRunsRightAwayAndReportsAChange() {
        Scenario c = watchedProject();
        answer(c, finds(run(ProductStatus.DOWN)));
        NOW.updateAndGet(t -> t.plus(Duration.ofMinutes(1)));

        checkNow(c).expect(204);

        assertThat(statusOf(c, "cloud-run")).isEqualTo(ProductStatus.DOWN);
        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("Google Cloud Run is down");
        assertThat(Instant.parse(get("/api/projects", asUser(c.user())).str("$.projects[0].lastCheckAt")))
                .isEqualTo(NOW.get());
    }

    @Test
    void checkNowWithoutAChangeSendsNothingEvenWhenAlways() {
        Scenario c = watchedProject();
        put("/api/projects/" + c.projectId() + "/report-mode", body("reportMode", "ALWAYS"), asUser(c.user()))
                .expect(200);
        AtomicInteger calls = new AtomicInteger();
        answer(c, () -> {
            calls.incrementAndGet();
            return new Inspection(List.of(run(ProductStatus.UP)));
        });

        checkNow(c).expect(204);

        assertThat(calls.get()).isPositive();
        assertThat(discordReceived(c.name())).isEmpty();
    }

    @Test
    void checkNowOfSomeoneElsesProjectIsNotFound() {
        Scenario c = watchedProject();
        AtomicInteger calls = new AtomicInteger();
        answer(c, () -> {
            calls.incrementAndGet();
            return new Inspection(List.of(run(ProductStatus.UP)));
        });

        post("/api/projects/" + c.projectId() + "/check", null, asUser(newUser())).expect(404);

        assertThat(calls.get()).isZero();
    }

    @Test
    void checkNowOfAProjectWithoutProvidersIsRefused() {
        UUID user = newUser();
        String id = post("/api/projects", body("schedule", defaultSchedule(), "name", "Empty", "description", null,
                "providers", List.of()), asUser(user)).expect(201).str("$.id");

        ApiResponse r = post("/api/projects/" + id + "/check", null, asUser(user)).expect(400);

        assertThat(r.str("$.detail")).isEqualTo("This project has no provider to check.");
    }

    @Test
    void checkNowWaitsForARunningTick() throws Exception {
        Scenario c = watchedProject();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger atTheSameTime = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        answer(c, () -> {
            most.accumulateAndGet(atTheSameTime.incrementAndGet(), Math::max);
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            atTheSameTime.decrementAndGet();
            return new Inspection(List.of(run(ProductStatus.DOWN)));
        });
        NOW.updateAndGet(t -> t.truncatedTo(ChronoUnit.HOURS).plus(Duration.ofHours(1)));

        CompletableFuture<OptionalInt> tick = CompletableFuture.supplyAsync(service::tick);
        CompletableFuture<ApiResponse> manual;
        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            manual = CompletableFuture.supplyAsync(() -> checkNow(c));
            Thread.sleep(200);
            assertThat(manual).isNotDone();
        } finally {
            release.countDown();
        }
        assertThat(tick.get(10, TimeUnit.SECONDS)).isPresent();
        manual.get(10, TimeUnit.SECONDS).expect(204);
        assertThat(most.get()).isEqualTo(1);
        // the tick reported the outage; the manual run that followed saw no change
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    // a stream of "check now" must not keep the scheduled checks away: a tick that arrives during one waits for it
    @Test
    void aTickThatArrivesDuringCheckNowWaitsInsteadOfBeingSkipped() throws Exception {
        Scenario c = watchedProject();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        answer(c, () -> {
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new Inspection(List.of(run(ProductStatus.UP)));
        });
        NOW.updateAndGet(t -> t.truncatedTo(ChronoUnit.HOURS).plus(Duration.ofHours(1)));

        CompletableFuture<ApiResponse> manual = CompletableFuture.supplyAsync(() -> checkNow(c));
        CompletableFuture<OptionalInt> tick;
        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            tick = CompletableFuture.supplyAsync(service::tick);
            Thread.sleep(200);
            assertThat(tick).isNotDone();
        } finally {
            release.countDown();
        }
        manual.get(10, TimeUnit.SECONDS).expect(204);
        assertThat(tick.get(10, TimeUnit.SECONDS)).isPresent();
    }

    // ------------------------------------------------------------------ failures that must not spread

    @Test
    void aFailingReportDoesNotStopOtherProjects() {
        Scenario a = watchedProject();
        Scenario b = watchedProject();
        answer(a, finds(run(ProductStatus.DOWN)));
        answer(b, finds(run(ProductStatus.DOWN)));
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedChannels).findAllByProjectId(UUID.fromString(a.projectId()));

        nextHour();

        assertThat(discordReceived(b.name())).hasSize(1);
        assertThat(statusOf(a, "cloud-run")).isEqualTo(ProductStatus.DOWN);
        assertThat(statusOf(b, "cloud-run")).isEqualTo(ProductStatus.DOWN);
        assertThat(events(b, "cloud-run", "DOWN")).isEqualTo(1);
    }

    @Test
    void aFailingNotifierDoesNotStopTheOthers() {
        Scenario c = watchedProject();
        put("/api/projects/" + c.projectId() + "/channels",
                List.of(body("type", "DISCORD", "active", true, "target", WEBHOOK),
                        body("type", "EMAIL", "active", true, "target", null)), asUser(c.user())).expect(200);
        doThrow(new DeliveryFailedException("Resend down")).when(email).send(anyString(), any());
        answer(c, finds(run(ProductStatus.DOWN)));

        nextHour();

        assertThat(messages(email, c.name())).hasSize(1);
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void whatsappNeverReceives() {
        Scenario c = watchedProject();
        // even if someone turns WhatsApp on straight in the database, it has no notifier and is ignored
        jdbc.update("insert into alert_channel (id, project_id, type, active) values (?::uuid, ?::uuid, 'WHATSAPP', true)",
                UUID.randomUUID().toString(), c.projectId());
        answer(c, finds(run(ProductStatus.DOWN)));

        nextHour();

        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void failingToRecordInTheDatabaseDoesNotStopTheReport() {
        Scenario c = watchedProject();
        answer(c, finds(run(ProductStatus.DOWN)));
        doThrow(new DataAccessResourceFailureException("database down")).when(storedEvents).saveAll(any());

        nextHour();

        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void failingToLoadOneProductsHistoryDoesNotLoseAnothersReport() {
        Scenario down = watchedProject();
        answer(down, finds(run(ProductStatus.DOWN)));
        // a new project (its product not in memory yet) whose history cannot be read: database down at that moment
        Scenario fresh = projectWithDiscord();
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedEvents).findFirstByProductIdOrderByOccurredAtDesc(any());

        nextHour();

        assertThat(discordReceived(down.name())).hasSize(1);
        // the product that could not be loaded sits out this run and is tried again in the next one
        assertThat(state.of(productId(fresh, "cloud-run"))).isEmpty();
    }

    @Test
    void aDeletedProjectDoesNotReportNorStayInTheState() {
        Scenario c = watchedProject();
        answer(c, finds(run(ProductStatus.DOWN)));
        nextHour();
        UUID product = productId(c, "cloud-run");

        delete("/api/projects/" + c.projectId(), asUser(c.user())).expect(204);
        answer(c, finds(run(ProductStatus.UP)));
        nextHour();

        assertThat(discordReceived(c.name())).hasSize(1);
        assertThat(state.of(product)).isEmpty();
        assertThat(state.lastRun(UUID.fromString(c.projectId()))).isEmpty();
    }

    @Test
    void removingTheProviderForgetsItsProducts() {
        Scenario c = watchedProject();
        UUID product = productId(c, "cloud-run");

        put("/api/projects/" + c.projectId(), body("name", c.name(), "description", null, "providers", List.of(),
                "schedule", defaultSchedule()), asUser(c.user())).expect(200);

        assertThat(state.of(product)).isEmpty();
        assertThat(productId(c, "cloud-run")).isNull();
    }
}
