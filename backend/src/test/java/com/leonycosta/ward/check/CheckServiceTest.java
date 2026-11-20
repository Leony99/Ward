package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertChannelRepository;
import com.leonycosta.ward.alert.AlertMessage;
import com.leonycosta.ward.alert.AlertType;
import com.leonycosta.ward.alert.ChannelType;
import com.leonycosta.ward.alert.DeliveryFailedException;
import com.leonycosta.ward.alert.DiscordNotifier;
import com.leonycosta.ward.alert.EmailNotifier;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The whole check cycle: checks the components, decides by the rule, records only the changes and alerts the
// channels. The HTTP checker and the notifiers are replaced by doubles: the tests say what each address answers
// and check who got an alert.
class CheckServiceTest extends IntegrationTest {

    private static final String WEBHOOK = "https://discord.com/api/webhooks/1/test";

    @MockitoBean
    Checker checker;

    @MockitoBean
    DiscordNotifier discord;

    @MockitoBean
    EmailNotifier email;

    // the real repository, but one a test can make fail (database down)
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
        when(discord.type()).thenReturn(ChannelType.DISCORD);
        when(email.type()).thenReturn(ChannelType.EMAIL);
        when(checker.check(anyString())).thenAnswer(inv -> {
            String url = inv.getArgument(0);
            return answers.getOrDefault(url, () -> ok()).get();
        });
    }

    private static CheckResult ok() {
        return new CheckResult(true, 200, null, 50, Instant.now());
    }

    private static CheckResult failure() {
        return new CheckResult(false, 503, null, 90, Instant.now());
    }

    private void answer(String url, Supplier<CheckResult> result) {
        answers.put(url, result);
    }

    // ------------------------------------------------------------------ scenario

    private record Scenario(UUID user, String projectId, String name, String componentId, String url) {
    }

    // A project with one monitored component and Discord turned on
    private Scenario projectWithDiscord() {
        UUID user = newUser();
        String name = "Project " + unique();
        String url = "https://8.8.8.8/" + unique();
        ApiResponse r = post("/api/projects", body("name", name, "description", null, "components",
                List.of(body("name", "API", "providerLabel", null, "url", url))), asUser(user)).expect(201);
        String projectId = r.str("$.id");
        put("/api/projects/" + projectId + "/channels",
                List.of(body("type", "DISCORD", "active", true, "target", WEBHOOK)), asUser(user)).expect(200);
        return new Scenario(user, projectId, name, r.str("$.components[0].id"), url);
    }

    private void cycle() {
        assertThat(service.checkAll()).isTrue();
    }

    // messages Discord received about this project
    private List<AlertMessage> discordReceived(String project) {
        return messages(discord, project);
    }

    private static List<AlertMessage> messages(Object notifier, String project) {
        return mockingDetails(notifier).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("send"))
                .map(i -> (AlertMessage) i.getArgument(1))
                .filter(m -> m.project().equals(project))
                .toList();
    }

    private int events(String componentId, String status) {
        return jdbc.queryForObject("select count(*) from status_event where component_id = ?::uuid and status = ?",
                Integer.class, componentId, status);
    }

    private int events(String componentId) {
        return jdbc.queryForObject("select count(*) from status_event where component_id = ?::uuid", Integer.class,
                componentId);
    }

    // ------------------------------------------------------------------ tests

    @Test
    void twoFailuresRecordOneDownEventAndSendOneAlert() {
        Scenario c = projectWithDiscord();
        cycle();
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        assertThat(discordReceived(c.name())).isEmpty();
        cycle();

        assertThat(events(c.componentId(), "DOWN")).isEqualTo(1);
        List<AlertMessage> received = discordReceived(c.name());
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().type()).isEqualTo(AlertType.DOWN);
        assertThat(received.getFirst().component()).isEqualTo("API");
        assertThat(received.getFirst().httpStatus()).isEqualTo(503);
        verify(discord, atLeast(1)).send(eq(WEBHOOK), any());
    }

    @Test
    void alertIsWrittenInTheOwnersSavedLanguage() {
        Scenario c = projectWithDiscord();
        put("/api/me/locale", body("locale", "pt-BR"), asUser(c.user())).expect(200);
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        cycle();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(AlertMessage::locale).isEqualTo(Languages.PT_BR);
    }

    @Test
    void ownerWithoutASavedLanguageGetsEnglish() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        cycle();

        assertThat(discordReceived(c.name())).singleElement()
                .extracting(AlertMessage::locale).isEqualTo(Locale.ENGLISH);
    }

    @Test
    void thirdFailureRecordsNothingAndDoesNotAlert() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        cycle();
        cycle();

        assertThat(events(c.componentId(), "DOWN")).isEqualTo(1);
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void noChangeDoesNotTouchTheDatabase() {
        Scenario c = projectWithDiscord();
        cycle();
        int afterTheFirst = events(c.componentId());

        cycle();
        cycle();
        cycle();

        assertThat(afterTheFirst).isEqualTo(1);
        assertThat(events(c.componentId())).isEqualTo(1);
    }

    @Test
    void componentWithoutUrlIsNotChecked() {
        UUID user = newUser();
        post("/api/projects", body("name", "No url", "description", null, "components",
                List.of(body("name", "Database", "providerLabel", "Neon", "url", null))), asUser(user)).expect(201);

        cycle();

        verify(checker, never()).check(null);
        assertThat(get("/api/projects", asUser(user)).str("$.projects[0].components[0].status"))
                .isEqualTo("UNMONITORED");
    }

    @Test
    void whatsappNeverReceives() {
        Scenario c = projectWithDiscord();
        // even if someone turns WhatsApp on straight in the database, it has no notifier and is ignored
        jdbc.update("insert into alert_channel (id, project_id, type, active) values (?::uuid, ?::uuid, 'WHATSAPP', true)",
                UUID.randomUUID().toString(), c.projectId());
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        cycle();

        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void aFailingNotifierDoesNotStopTheOthers() {
        Scenario c = projectWithDiscord();
        put("/api/projects/" + c.projectId() + "/channels", List.of(body("type", "EMAIL", "active", true, "target", null)),
                asUser(c.user())).expect(200);
        doThrow(new DeliveryFailedException("Resend down")).when(email).send(anyString(), any());
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        cycle();

        assertThat(messages(email, c.name())).hasSize(1);
        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void failingToRecordInTheDatabaseDoesNotStopTheAlert() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);
        cycle();
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedEvents).saveAll(any());

        cycle();

        assertThat(discordReceived(c.name())).hasSize(1);
    }

    @Test
    void failingToLoadOneComponentsStateDoesNotLoseAnothersAlert() {
        Scenario down = projectWithDiscord();
        answer(down.url(), CheckServiceTest::failure);
        cycle();
        // a new component (not in memory yet) whose history cannot be read: database down at that moment
        Scenario fresh = projectWithDiscord();
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedEvents).findFirstByComponentIdAndUrlOrderByOccurredAtDesc(
                        eq(UUID.fromString(fresh.componentId())), anyString());

        cycle();

        assertThat(discordReceived(down.name())).hasSize(1);
        // the component that could not be loaded sits out this cycle and is tried again in the next one
        assertThat(state.of(UUID.fromString(fresh.componentId()))).isEmpty();
    }

    @Test
    void failingToFetchOneProjectsChannelsDoesNotLoseAnothersAlert() {
        Scenario a = projectWithDiscord();
        Scenario b = projectWithDiscord();
        answer(a.url(), CheckServiceTest::failure);
        answer(b.url(), CheckServiceTest::failure);
        cycle();
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(storedChannels).findAllByProjectId(UUID.fromString(a.projectId()));

        cycle();

        assertThat(discordReceived(b.name())).hasSize(1);
        assertThat(state.lastCheckAt()).isNotNull();
    }

    @Test
    void restartDuringAnOpenOutageDoesNotRepeatDownAndAlertsRecovered() {
        Scenario c = projectWithDiscord();
        // outage alerted 30 min ago, before Ward restarted
        jdbc.update("insert into status_event (id, component_id, url, status, occurred_at) values (?::uuid, ?::uuid, ?, 'DOWN', ?)",
                UUID.randomUUID().toString(), c.componentId(), c.url(),
                Timestamp.from(Instant.now().minus(Duration.ofMinutes(30))));
        state.forget(List.of(UUID.fromString(c.componentId())));
        answer(c.url(), CheckServiceTest::failure);

        cycle();
        cycle();
        assertThat(discordReceived(c.name())).isEmpty();

        answer(c.url(), CheckServiceTest::ok);
        cycle();

        List<AlertMessage> received = discordReceived(c.name());
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().type()).isEqualTo(AlertType.RECOVERED);
        assertThat(received.getFirst().downFor()).isGreaterThanOrEqualTo(Duration.ofMinutes(29));
    }

    @Test
    void changingTheUrlDuringAnOutageResetsTheState() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);
        cycle();
        cycle();
        assertThat(discordReceived(c.name())).hasSize(1);

        String newUrl = "https://8.8.4.4/" + unique();
        put("/api/projects/" + c.projectId(), body("name", c.name(), "description", null, "components",
                List.of(body("id", c.componentId(), "name", "API", "providerLabel", null, "url", newUrl))),
                asUser(c.user())).expect(200);
        cycle();

        // the new address answers fine, but it did not "come back": it had never gone down
        assertThat(discordReceived(c.name())).hasSize(1);
        assertThat(state.of(UUID.fromString(c.componentId()))).get()
                .extracting(ComponentState::status).isEqualTo(ComponentStatus.UP);
    }

    @Test
    void removedComponentDoesNotAlertNorStayInTheState() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);
        cycle();
        cycle();

        delete("/api/projects/" + c.projectId(), asUser(c.user())).expect(204);
        answer(c.url(), CheckServiceTest::ok);
        cycle();

        assertThat(discordReceived(c.name())).hasSize(1);
        assertThat(state.of(UUID.fromString(c.componentId()))).isEmpty();
    }

    @Test
    void runningCycleIgnoresTheSecond() throws Exception {
        Scenario c = projectWithDiscord();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        answer(c.url(), () -> {
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ok();
        });

        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(service::checkAll);
        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(service.checkAll()).isFalse();
        } finally {
            release.countDown();
        }
        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void aSlowComponentDoesNotDelayTheOthers() {
        UUID user = newUser();
        String slow = "https://8.8.8.8/slow-" + unique();
        List<Map<String, Object>> components = new ArrayList<>();
        components.add(body("name", "Slow", "providerLabel", null, "url", slow));
        for (int i = 0; i < 5; i++) {
            components.add(body("name", "Fast " + i, "providerLabel", null, "url", "https://8.8.4.4/f" + i + "-" + unique()));
        }
        post("/api/projects", body("name", "Many", "description", null, "components", components), asUser(user)).expect(201);
        answer(slow, () -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ok();
        });

        long start = System.nanoTime();
        cycle();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
        ApiResponse dashboard = get("/api/projects", asUser(user)).expect(200);
        assertThat(dashboard.list("$.projects[0].components[*].status")).containsOnly("UP");
    }

    @Test
    void dashboardShowsTheStatusFromMemory() {
        Scenario c = projectWithDiscord();
        ApiResponse before = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(before.str("$.projects[0].components[0].status")).isEqualTo("CHECKING");

        cycle();

        ApiResponse after = get("/api/projects", asUser(c.user())).expect(200);
        assertThat(after.str("$.lastCheckAt")).isNotNull();
        assertThat(after.str("$.projects[0].components[0].status")).isEqualTo("UP");
        assertThat(after.str("$.projects[0].components[0].httpStatus")).isEqualTo("200");
        assertThat(after.str("$.projects[0].components[0].latencyMs")).isEqualTo("50");
        assertThat(after.str("$.projects[0].components[0].checkedAt")).isNotNull();
    }

    @Test
    void dashboardShowsDownWithTheStatusCode() {
        Scenario c = projectWithDiscord();
        answer(c.url(), CheckServiceTest::failure);
        cycle();
        cycle();

        ApiResponse r = get("/api/projects", asUser(c.user())).expect(200);

        assertThat(r.str("$.projects[0].components[0].status")).isEqualTo("DOWN");
        assertThat(r.str("$.projects[0].components[0].httpStatus")).isEqualTo("503");
    }
}
