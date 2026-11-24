package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertChannelRepository;
import com.leonycosta.ward.alert.ChannelType;
import com.leonycosta.ward.alert.DeliveryFailedException;
import com.leonycosta.ward.alert.DiscordNotifier;
import com.leonycosta.ward.alert.EmailNotifier;
import com.leonycosta.ward.alert.Notice;
import com.leonycosta.ward.support.ApiResponse;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The whole tick: picks the due projects, checks their components (with one retry after a failure), decides by the
// rule, records only the changes and sends one report per project. The HTTP checker, the notifiers and the clock are
// replaced by doubles: the tests say what each address answers, what time it is, and check who got a report.
//
// The test projects are checked every 60 min: nextHour() moves the clock to the next whole hour (a slot for all of
// them) and ticks; tick() moves it 5 min, off any slot. The clock only moves forward, across all the tests here.
@TestPropertySource(properties = "ward.check.retry-delay=50ms")
class CheckServiceTest extends IntegrationTest {

    private static final String WEBHOOK = "https://discord.com/api/webhooks/1/test";
    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    // 10 min past a whole hour, so the first tick is never on a slot by accident
    private static final AtomicReference<Instant> NOW =
            new AtomicReference<>(Instant.now().truncatedTo(ChronoUnit.HOURS).plus(Duration.ofMinutes(10)));

    @MockitoBean
    Checker checker;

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

    // what each address answers; anything not here answers 200
    private final Map<String, Supplier<CheckResult>> answers = new ConcurrentHashMap<>();

    @BeforeEach
    void prepare() {
        when(clock.instant()).thenAnswer(i -> NOW.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(discord.type()).thenReturn(ChannelType.DISCORD);
        when(email.type()).thenReturn(ChannelType.EMAIL);
        when(checker.check(anyString())).thenAnswer(inv -> {
            String url = inv.getArgument(0);
            return answers.getOrDefault(url, CheckServiceTest::ok).get();
        });
    }

    private static CheckResult ok() {
        return new CheckResult(true, 200, null, 50, NOW.get());
    }

    private static CheckResult failure() {
        return new CheckResult(false, 503, null, 90, NOW.get());
    }

    private void answer(String url, Supplier<CheckResult> result) {
        answers.put(url, result);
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

    private record Scenario(UUID user, String projectId, String name, String componentId, String url) {
    }

    // A project with one monitored component and Discord turned on. Nothing has run yet.
    private Scenario projectWithDiscord() {
        UUID user = newUser();
        String name = "Project " + unique();
        String url = "https://8.8.8.8/" + unique();
        ApiResponse r = post("/api/projects", body("schedule", defaultSchedule(), "name", name, "description", null,
                "components", List.of(body("name", "API", "providerLabel", null, "url", url))), asUser(user))
                .expect(201);
        String projectId = r.str("$.id");
        put("/api/projects/" + projectId + "/channels",
                List.of(body("type", "DISCORD", "active", true, "target", WEBHOOK)), asUser(user)).expect(200);
        return new Scenario(user, projectId, name, r.str("$.components[0].id"), url);
    }

    // A project that already had its first run (up, nothing reported)
    private Scenario watchedProject() {
        Scenario c = projectWithDiscord();
        tick();
        assertThat(discordReceived(c.name())).isEmpty();
        assertThat(statusOf(c.componentId())).isEqualTo(ComponentStatus.UP);
        return c;
    }

    // reports Discord received about this project
    private List<Notice> discordReceived(String project) {
        return messages(discord, project);
    }

    private static List<Notice> messages(Object notifier, String project) {
        return mockingDetails(notifier).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("send"))
                .map(i -> (Notice) i.getArgument(1))
                .filter(m -> m.title().startsWith(project + " — "))
                .toList();
    }

    private long checksOf(String url) {
        return mockingDetails(checker).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("check") && url.equals(i.getArgument(0)))
                .count();
    }

    private int events(String componentId, String status) {
        return jdbc.queryForObject("select count(*) from status_event where component_id = ?::uuid and status = ?",
                Integer.class, componentId, status);
    }

    private int events(String componentId) {
        return jdbc.queryForObject("select count(*) from status_event where component_id = ?::uuid", Integer.class,
                componentId);
    }

    private ComponentStatus statusOf(String componentId) {
        return state.of(UUID.fromString(componentId)).map(ComponentState::status).orElse(null);
    }

    // ------------------------------------------------------------------ retry and the rule

    @Test
    void retriesOnceAfterAFailure() {
        Scenario c = watchedProject();
        long before = checksOf(c.url());
        AtomicInteger calls = new AtomicInteger();
        answer(c.url(), () -> calls.incrementAndGet() == 1 ? failure() : ok());

        nextHour();

        assertThat(checksOf(c.url()) - before).isEqualTo(2);
        assertThat(statusOf(c.componentId())).isEqualTo(ComponentStatus.UP);
        assertThat(discordReceived(c.name())).isEmpty();
    }

    @Test
    void wentDownSendsOneReportAndRecordsDown() {
        Scenario c = watchedProject();
        answer(c.url(), CheckServiceTest::failure);

        nextHour();

        assertThat(events(c.componentId(), "DOWN")).isEqualTo(1);
        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().title()).startsWith(c.name() + " — API is down · check of ");
        assertThat(received.getFirst().lines().getFirst()).contains("HTTP 503", "down since");
        assertThat(received.getFirst().tone()).isEqualTo(Notice.Tone.BAD);
        // only this project's sends: projects left down by other tests may come back on the same hour
        assertThat(mockingDetails(discord).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("send"))
                .filter(i -> ((Notice) i.getArgument(1)).title().startsWith(c.name() + " — "))
                .map(i -> (String) i.getArgument(0)))
                .containsExactly(WEBHOOK);
    }

    @Test
    void stillDownSendsNothing() {
        Scenario c = watchedProject();
        answer(c.url(), CheckServiceTest::failure);
        nextHour();

        nextHour();
        nextHour();

        assertThat(events(c.componentId(), "DOWN")).isEqualTo(1);
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void cameBackSendsReport() {
        Scenario c = watchedProject();
        answer(c.url(), CheckServiceTest::failure);
        nextHour();

        answer(c.url(), CheckServiceTest::ok);
        nextHour();

        List<Notice> received = discordReceived(c.name());
        assertThat(received).hasSize(2);
        assertThat(received.getLast().title()).contains("API is up");
        assertThat(received.getLast().lines().getFirst()).contains("was down for 1 h 0 min");
        assertThat(received.getLast().tone()).isEqualTo(Notice.Tone.GOOD);
        assertThat(events(c.componentId(), "UP")).isEqualTo(2);
    }

    @Test
    void aNewComponentThatIsAlreadyDownIsReportedRightAfterSaving() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);

        tick();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("API is down");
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
        assertThat(received.getFirst().title()).startsWith(c.name() + " — all up · check of ");
    }

    @Test
    void reportIsWrittenInTheOwnersSavedLanguage() {
        Scenario c = watchedProject();
        put("/api/me/locale", body("locale", "pt-BR"), asUser(c.user())).expect(200);
        answer(c.url(), CheckServiceTest::failure);

        nextHour();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("API fora do ar · checagem das ");
    }

    @Test
    void noChangeDoesNotTouchTheDatabase() {
        Scenario c = watchedProject();
        int afterTheFirst = events(c.componentId());

        nextHour();
        nextHour();

        assertThat(afterTheFirst).isEqualTo(1);
        assertThat(events(c.componentId())).isEqualTo(1);
    }

    @Test
    void componentWithoutUrlIsNotChecked() {
        UUID user = newUser();
        post("/api/projects", body("schedule", defaultSchedule(), "name", "No url", "description", null,
                "components", List.of(body("name", "Database", "providerLabel", "Neon", "url", null))), asUser(user))
                .expect(201);

        tick();

        verify(checker, never()).check(null);
        assertThat(get("/api/projects", asUser(user)).str("$.projects[0].components[0].status"))
                .isEqualTo("UNMONITORED");
    }

    // ------------------------------------------------------------------ schedules

    @Test
    void aProjectOffItsSlotDoesNotRun() {
        Scenario c = watchedProject();
        long before = checksOf(c.url());

        tick();
        tick();

        assertThat(checksOf(c.url())).isEqualTo(before);
    }

    @Test
    void changedScheduleIsUsedOnTheNextTick() {
        Scenario c = watchedProject();
        // every day at a time that is not the next hour
        String time = NOW.get().plus(Duration.ofHours(3)).atZone(SAO_PAULO).toLocalTime()
                .truncatedTo(ChronoUnit.HOURS).toString();
        put("/api/projects/" + c.projectId(), body("name", c.name(), "description", null,
                "components", List.of(body("id", c.componentId(), "name", "API", "providerLabel", null, "url", c.url())),
                "schedule", body("type", "DAILY", "intervalMinutes", null, "dailyTimes", List.of(time),
                        "timeZone", "America/Sao_Paulo")), asUser(c.user())).expect(200);
        tick();
        long before = checksOf(c.url());
        Instant lastRun = state.lastRun(UUID.fromString(c.projectId())).orElseThrow();

        nextHour();

        assertThat(checksOf(c.url())).isEqualTo(before);
        assertThat(state.lastRun(UUID.fromString(c.projectId()))).contains(lastRun);
    }

    @Test
    void dashboardShowsTheLastAndTheNextCheck() {
        Scenario c = projectWithDiscord();
        ApiResponse before = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(before.str("$.projects[0].components[0].status")).isEqualTo("CHECKING");
        assertThat(before.str("$.projects[0].lastCheckAt")).isNull();

        nextHour();

        ApiResponse after = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(Instant.parse(after.str("$.projects[0].lastCheckAt"))).isEqualTo(NOW.get());
        assertThat(Instant.parse(after.str("$.projects[0].nextCheckAt")))
                .isEqualTo(NOW.get().plus(Duration.ofHours(1)));
        assertThat(after.str("$.projects[0].components[0].status")).isEqualTo("UP");
        assertThat(after.str("$.projects[0].components[0].httpStatus")).isEqualTo("200");
        assertThat(after.str("$.projects[0].components[0].latencyMs")).isEqualTo("50");
    }

    // ------------------------------------------------------------------ restarts and overlaps

    @Test
    void restartDuringOutageDoesNotRepeatTheDownReport() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);
        // the outage was reported 30 min ago, before Ward restarted (memory empty)
        jdbc.update("insert into status_event (id, component_id, url, status, occurred_at) "
                        + "values (?::uuid, ?::uuid, ?, 'DOWN', ?)", UUID.randomUUID().toString(), c.componentId(),
                c.url(), Timestamp.from(NOW.get().minus(Duration.ofMinutes(30))));
        state.forget(List.of(UUID.fromString(c.componentId())));

        tick();
        nextHour();
        assertThat(discordReceived(c.name())).isEmpty();
        assertThat(statusOf(c.componentId())).isEqualTo(ComponentStatus.DOWN);

        answer(c.url(), CheckServiceTest::ok);
        nextHour();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("API is up");
    }

    @Test
    void overlappingTickIsIgnored() throws Exception {
        Scenario c = watchedProject();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        answer(c.url(), () -> {
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return failure();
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
        answer(c.url(), CheckServiceTest::failure);
        long before = checksOf(c.url());
        NOW.updateAndGet(t -> t.plus(Duration.ofMinutes(1)));

        checkNow(c).expect(204);

        assertThat(checksOf(c.url()) - before).isEqualTo(2);
        assertThat(statusOf(c.componentId())).isEqualTo(ComponentStatus.DOWN);
        assertThat(discordReceived(c.name())).singleElement()
                .extracting(Notice::title).asString().contains("API is down");
        assertThat(Instant.parse(get("/api/projects", asUser(c.user())).str("$.projects[0].lastCheckAt")))
                .isEqualTo(NOW.get());
    }

    @Test
    void checkNowWithoutAChangeSendsNothingEvenWhenAlways() {
        Scenario c = watchedProject();
        put("/api/projects/" + c.projectId() + "/report-mode", body("reportMode", "ALWAYS"), asUser(c.user()))
                .expect(200);
        long before = checksOf(c.url());

        checkNow(c).expect(204);

        assertThat(checksOf(c.url())).isGreaterThan(before);
        assertThat(discordReceived(c.name())).isEmpty();
    }

    @Test
    void checkNowOfSomeoneElsesProjectIsNotFound() {
        Scenario c = watchedProject();
        long before = checksOf(c.url());

        post("/api/projects/" + c.projectId() + "/check", null, asUser(newUser())).expect(404);

        assertThat(checksOf(c.url())).isEqualTo(before);
    }

    @Test
    void checkNowOfAProjectWithoutAddressesIsRefused() {
        UUID user = newUser();
        String id = post("/api/projects", body("schedule", defaultSchedule(), "name", "No url", "description", null,
                "components", List.of(body("name", "Database", "providerLabel", "Neon", "url", null))), asUser(user))
                .expect(201).str("$.id");

        ApiResponse r = post("/api/projects/" + id + "/check", null, asUser(user)).expect(400);

        assertThat(r.str("$.detail")).isEqualTo("This project has no address to check.");
    }

    @Test
    void checkNowWaitsForARunningTick() throws Exception {
        Scenario c = watchedProject();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger atTheSameTime = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        answer(c.url(), () -> {
            most.accumulateAndGet(atTheSameTime.incrementAndGet(), Math::max);
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            atTheSameTime.decrementAndGet();
            return failure();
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

    // ------------------------------------------------------------------ failures that must not spread

    @Test
    void aFailingReportDoesNotStopOtherProjects() {
        Scenario a = watchedProject();
        Scenario b = watchedProject();
        answer(a.url(), CheckServiceTest::failure);
        answer(b.url(), CheckServiceTest::failure);
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedChannels).findAllByProjectId(UUID.fromString(a.projectId()));

        nextHour();

        assertThat(discordReceived(b.name())).hasSize(1);
        assertThat(statusOf(a.componentId())).isEqualTo(ComponentStatus.DOWN);
        assertThat(statusOf(b.componentId())).isEqualTo(ComponentStatus.DOWN);
        assertThat(events(b.componentId(), "DOWN")).isEqualTo(1);
    }

    @Test
    void aFailingNotifierDoesNotStopTheOthers() {
        Scenario c = watchedProject();
        put("/api/projects/" + c.projectId() + "/channels",
                List.of(body("type", "DISCORD", "active", true, "target", WEBHOOK),
                        body("type", "EMAIL", "active", true, "target", null)), asUser(c.user())).expect(200);
        doThrow(new DeliveryFailedException("Resend down")).when(email).send(anyString(), any());
        answer(c.url(), CheckServiceTest::failure);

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
        answer(c.url(), CheckServiceTest::failure);

        nextHour();

        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void failingToRecordInTheDatabaseDoesNotStopTheReport() {
        Scenario c = watchedProject();
        answer(c.url(), CheckServiceTest::failure);
        doThrow(new DataAccessResourceFailureException("database down")).when(storedEvents).saveAll(any());

        nextHour();

        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void failingToLoadOneComponentsStateDoesNotLoseAnothersReport() {
        Scenario down = watchedProject();
        answer(down.url(), CheckServiceTest::failure);
        // a new component (not in memory yet) whose history cannot be read: database down at that moment
        Scenario fresh = projectWithDiscord();
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedEvents).findFirstByComponentIdAndUrlOrderByOccurredAtDesc(
                        eq(UUID.fromString(fresh.componentId())), anyString());

        nextHour();

        assertThat(discordReceived(down.name())).hasSize(1);
        // the component that could not be loaded sits out this run and is tried again in the next one
        assertThat(state.of(UUID.fromString(fresh.componentId()))).isEmpty();
    }

    @Test
    void changingTheUrlDuringAnOutageResetsTheState() {
        Scenario c = watchedProject();
        answer(c.url(), CheckServiceTest::failure);
        nextHour();
        assertThat(discordReceived(c.name())).hasSize(1);

        String newUrl = "https://8.8.4.4/" + unique();
        put("/api/projects/" + c.projectId(), body("schedule", defaultSchedule(), "name", c.name(),
                "description", null, "components",
                List.of(body("id", c.componentId(), "name", "API", "providerLabel", null, "url", newUrl))),
                asUser(c.user())).expect(200);
        tick();

        // the new address answers fine, but it did not "come back": it had never gone down
        assertThat(discordReceived(c.name())).hasSize(1);
        assertThat(statusOf(c.componentId())).isEqualTo(ComponentStatus.UP);
    }

    @Test
    void removedComponentDoesNotReportNorStayInTheState() {
        Scenario c = watchedProject();
        answer(c.url(), CheckServiceTest::failure);
        nextHour();

        delete("/api/projects/" + c.projectId(), asUser(c.user())).expect(204);
        answer(c.url(), CheckServiceTest::ok);
        nextHour();

        assertThat(discordReceived(c.name())).hasSize(1);
        assertThat(state.of(UUID.fromString(c.componentId()))).isEmpty();
        assertThat(state.lastRun(UUID.fromString(c.projectId()))).isEmpty();
    }

    @Test
    void aSlowComponentDoesNotDelayTheOthers() {
        UUID user = newUser();
        String slow = "https://8.8.8.8/slow-" + unique();
        List<Map<String, Object>> components = new ArrayList<>();
        components.add(body("name", "Slow", "providerLabel", null, "url", slow));
        for (int i = 0; i < 5; i++) {
            components.add(body("name", "Fast " + i, "providerLabel", null,
                    "url", "https://8.8.4.4/f" + i + "-" + unique()));
        }
        post("/api/projects", body("schedule", defaultSchedule(), "name", "Many", "description", null,
                "components", components), asUser(user)).expect(201);
        answer(slow, () -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ok();
        });

        long start = System.nanoTime();
        tick();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
        ApiResponse dashboard = get("/api/projects", asUser(user)).expect(200);
        assertThat(dashboard.list("$.projects[0].components[*].status")).containsOnly("UP");
    }
}
