package com.leonycosta.ward.project;

import com.leonycosta.ward.auth.CurrentUser;
import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.FakePickProvider;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;

// Projects and their connected providers: create, list, edit and delete, always only the user's own.
// The providers are the two fake ones of the tests ("fake" = Fake Cloud, "fake-two" = Other Cloud).
class ProjectTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private static Map<String, Object> project(String name, List<String> providers) {
        return withSchedule(name, providers, defaultSchedule());
    }

    private static Map<String, Object> withSchedule(String name, List<String> providers,
                                                    Map<String, Object> schedule) {
        return body("name", name, "description", "Clothing store", "providers", providers(providers), "schedule", schedule);
    }

    private static Map<String, Object> daily(String... times) {
        return body("type", "DAILY", "intervalMinutes", null, "dailyTimes", List.of(times),
                "timeZone", "America/Sao_Paulo");
    }

    private static Map<String, Object> every(int minutes) {
        return body("type", "INTERVAL", "intervalMinutes", minutes, "dailyTimes", null,
                "timeZone", "America/Sao_Paulo");
    }

    // Sends the schedule and expects a 400 with the error text, in English and in Portuguese
    private void rejects(Map<String, Object> schedule, String english, String portuguese) {
        UUID user = newUser();
        Map<String, Object> body = withSchedule("Shop", twoProviders(), schedule);

        assertThat(post("/api/projects", body, asUser(user)).expect(400).str("$.detail")).isEqualTo(english);
        assertThat(post("/api/projects", body, inPortuguese(asUser(user))).expect(400).str("$.detail"))
                .isEqualTo(portuguese);
    }

    private ApiResponse create(UUID user, String name, List<String> providers) {
        return post("/api/projects", project(name, providers), asUser(user));
    }

    private static List<String> twoProviders() {
        return List.of("fake", "fake-two");
    }

    @Test
    void listsOnlyTheUsersProjects() {
        UUID owner = newUser();
        UUID other = newUser();
        create(owner, "Owner's", twoProviders()).expect(201);
        create(other, "Other's", twoProviders()).expect(201);

        ApiResponse r = get("/api/projects", asUser(owner)).expect(200);

        assertThat(r.list("$.projects[*].name")).containsExactly("Owner's");
        assertThat(r.list("$.projects[0].providers[*].name")).containsExactly("Fake Cloud", "Other Cloud");
    }

    @Test
    void anotherUsersProjectGives404OnPutAndDelete() {
        UUID owner = newUser();
        UUID intruder = newUser();
        String id = create(owner, "Private", twoProviders()).expect(201).str("$.id");

        put("/api/projects/" + id, project("Hijacked", twoProviders()), asUser(intruder)).expect(404);
        delete("/api/projects/" + id, asUser(intruder)).expect(404);

        assertThat(get("/api/projects", asUser(owner)).list("$.projects[*].name")).containsExactly("Private");
    }

    // ------------------------------------------------------------------ connected providers (the boxes)

    private ApiResponse withProviders(UUID user, String name, List<String> providers) {
        return post("/api/projects", body("name", name, "description", null,
                "providers", providers(providers), "schedule", defaultSchedule()), asUser(user));
    }

    private ApiResponse editProviders(UUID user, String id, List<String> providers) {
        return put("/api/projects/" + id, body("name", "Shop", "description", null,
                "providers", providers(providers), "schedule", defaultSchedule()), asUser(user));
    }

    @Test
    void connectsProvidersInTheGivenOrder() {
        ApiResponse r = withProviders(newUser(), "Shop", List.of("fake-two", "fake")).expect(201);

        assertThat(r.list("$.providers[*].provider")).containsExactly("fake-two", "fake");
        assertThat(r.list("$.providers[*].name")).containsExactly("Other Cloud", "Fake Cloud");
        assertThat(r.list("$.providers[0].products")).isEmpty();
        assertThat(r.str("$.providers[0].unreachable")).isEqualTo("false");
    }

    @Test
    void editKeepsTheProvidersThatStayAndRemovesTheOthersWithTheirProducts() {
        UUID user = newUser();
        ApiResponse created = withProviders(user, "Shop", List.of("fake", "fake-two")).expect(201);
        String id = created.str("$.id");
        String fake = created.str("$.providers[0].id");
        String other = created.str("$.providers[1].id");
        jdbc.update("insert into provider_product (id, project_provider_id, product, name, resources, position, "
                + "discovered_at) values (?::uuid, ?::uuid, 'run', 'Run', 'a', 0, now())",
                UUID.randomUUID().toString(), fake);

        ApiResponse edited = editProviders(user, id, List.of("fake-two")).expect(200);

        assertThat(edited.list("$.providers[*].id")).containsExactly(other);
        assertThat(jdbc.queryForObject("select count(*) from provider_product where project_provider_id = ?::uuid",
                Integer.class, fake)).isZero();
    }

    @Test
    void storedProductsShowWithTheirResourcesWhileChecking() {
        UUID user = newUser();
        String connection = withProviders(user, "Shop", List.of("fake")).expect(201).str("$.providers[0].id");
        jdbc.update("insert into provider_product (id, project_provider_id, product, name, resources, position, "
                + "discovered_at) values (?::uuid, ?::uuid, 'sched', 'Cloud Scheduler', ?, 0, now())",
                UUID.randomUUID().toString(), connection, "job-a\njob-b");

        ApiResponse r = get("/api/projects", asUser(user)).expect(200);

        assertThat(r.str("$.projects[0].providers[0].products[0].name")).isEqualTo("Cloud Scheduler");
        assertThat(r.list("$.projects[0].providers[0].products[0].resources")).containsExactly("job-a", "job-b");
        assertThat(r.str("$.projects[0].providers[0].products[0].status")).isEqualTo("CHECKING");
    }

    @Test
    void unknownOrRepeatedProviderIsRefused() {
        UUID user = newUser();

        assertThat(withProviders(user, "Shop", List.of("nope")).expect(400).str("$.detail"))
                .isEqualTo("Unknown provider: nope.");
        assertThat(withProviders(user, "Shop", List.of("fake", "fake")).expect(400).str("$.detail"))
                .isEqualTo("Fake Cloud is connected twice.");
    }

    @Test
    void aConnectionWhoseProviderIsGoneStillShowsByItsKey() {
        UUID user = newUser();
        String id = withProviders(user, "Shop", List.of()).expect(201).str("$.id");
        jdbc.update("insert into project_provider (id, project_id, provider, position, created_at) "
                + "values (?::uuid, ?::uuid, 'ghost', 0, now())", UUID.randomUUID().toString(), id);

        assertThat(get("/api/projects", asUser(user)).expect(200).str("$.projects[0].providers[0].name"))
                .isEqualTo("ghost");
    }

    // ------------------------------------------------------------------ providers that need a key

    private ApiResponse withKey(UUID user, String credentials) {
        return post("/api/projects", body("name", "Shop", "description", null,
                "providers", List.of(body("provider", "fake-key", "credentials", credentials)),
                "schedule", defaultSchedule()), asUser(user));
    }

    @Test
    void aProviderThatNeedsAKeyCannotBeConnectedWithoutOne() {
        assertThat(withKey(newUser(), null).expect(400).str("$.detail")).isEqualTo("Keyed Cloud needs a key.");
    }

    @Test
    void aRefusedKeyIsNotSaved() {
        UUID user = newUser();

        assertThat(withKey(user, "bad").expect(400).str("$.detail"))
                .isEqualTo("The key for Keyed Cloud was not accepted: this is not a valid key");
        assertThat(get("/api/projects", asUser(user)).list("$.projects")).isEmpty();
    }

    @Test
    void anAcceptedKeyIsStoredEncryptedAndOnlyTheAccountComesBack() {
        UUID user = newUser();
        ApiResponse r = withKey(user, "good").expect(201);

        assertThat(r.str("$.providers[0].account")).isEqualTo("acct");
        assertThat(r.body()).doesNotContain("good");
        byte[] stored = jdbc.queryForObject("select credentials from project_provider where id = ?::uuid",
                byte[].class, r.str("$.providers[0].id"));
        assertThat(stored).isNotEmpty();
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("good");
    }

    @Test
    void editingWithoutAKeyKeepsTheStoredOne() {
        UUID user = newUser();
        String id = withKey(user, "good").expect(201).str("$.id");
        byte[] before = jdbc.queryForObject("select credentials from project_provider where project_id = ?::uuid",
                byte[].class, id);

        put("/api/projects/" + id, body("name", "Shop", "description", null,
                "providers", List.of(body("provider", "fake-key", "credentials", null)),
                "schedule", defaultSchedule()), asUser(user)).expect(200);

        assertThat(jdbc.queryForObject("select credentials from project_provider where project_id = ?::uuid",
                byte[].class, id)).isEqualTo(before);
        assertThat(get("/api/projects", asUser(user)).str("$.projects[0].providers[0].account")).isEqualTo("acct");
    }

    // ------------------------------------------------------------------ providers whose key reaches more than the project

    @Autowired
    FakePickProvider fakePick;

    private ApiResponse picking(UUID user, Object resources) {
        return post("/api/projects", body("name", "Site", "description", null,
                "providers", List.of(body("provider", "fake-pick", "credentials", "good", "resources", resources)),
                "schedule", defaultSchedule()), asUser(user));
    }

    @Test
    void theTickedResourcesAreStoredAndComeBack() {
        UUID user = newUser();

        ApiResponse r = picking(user, body("sites", List.of("a"))).expect(201);

        assertThat(r.list("$.providers[0].resources.sites")).containsExactly("a");
        assertThat(get("/api/projects", asUser(user)).list("$.projects[0].providers[0].resources.sites"))
                .containsExactly("a");
    }

    @Test
    void nothingTickedIsRefused() {
        UUID user = newUser();

        assertThat(picking(user, body("sites", List.of())).expect(400).str("$.detail"))
                .isEqualTo("Choose which resources of Picked Cloud this project uses.");
        picking(user, null).expect(400);
        assertThat(get("/api/projects", asUser(user)).list("$.projects")).isEmpty();
    }

    @Test
    void editingWithoutResourcesKeepsTheChoice() {
        UUID user = newUser();
        String id = picking(user, body("sites", List.of("a", "b"))).expect(201).str("$.id");

        put("/api/projects/" + id, body("name", "Site", "description", null,
                "providers", List.of(body("provider", "fake-pick", "credentials", null, "resources", null)),
                "schedule", defaultSchedule()), asUser(user)).expect(200);

        assertThat(get("/api/projects", asUser(user)).list("$.projects[0].providers[0].resources.sites"))
                .containsExactly("a", "b");
    }

    @Test
    void theAccountsResourcesAreListedWithTheStoredKey() {
        UUID user = newUser();
        String id = picking(user, body("sites", List.of("a"))).expect(201).str("$.id");

        ApiResponse r = get("/api/projects/" + id + "/providers/fake-pick/resources", asUser(user)).expect(200);

        assertThat(r.list("$.sites")).containsExactly("a", "b");
        assertThat(r.list("$.files")).containsExactly("x");
        get("/api/projects/" + id + "/providers/fake-pick/resources", asUser(newUser())).expect(404);
    }

    @Test
    void theProviderReceivesOnlyTheTickedResources() {
        UUID user = newUser();
        String id = picking(user, body("sites", List.of("b"), "files", List.of())).expect(201).str("$.id");

        post("/api/projects/" + id + "/check", null, asUser(user)).expect(204);

        assertThat(fakePick.received(UUID.fromString(id))).isEqualTo(java.util.Map.of("sites", List.of("b")));
    }

    // ------------------------------------------------------------------ order (dragging the cards)

    private List<String> dashboardNames(UUID user) {
        return get("/api/projects", asUser(user)).expect(200).list("$.projects[*].name");
    }

    @Test
    void newProjectsGoToTheEnd() {
        UUID user = newUser();
        create(user, "A", twoProviders()).expect(201);
        create(user, "B", twoProviders()).expect(201);
        create(user, "C", twoProviders()).expect(201);

        assertThat(dashboardNames(user)).containsExactly("A", "B", "C");
    }

    @Test
    void savedOrderIsTheDashboardOrder() {
        UUID user = newUser();
        String a = create(user, "A", twoProviders()).expect(201).str("$.id");
        String b = create(user, "B", twoProviders()).expect(201).str("$.id");
        String c = create(user, "C", twoProviders()).expect(201).str("$.id");

        put("/api/projects/order", body("ids", List.of(c, a, b)), asUser(user)).expect(204);
        create(user, "D", twoProviders()).expect(201);

        assertThat(dashboardNames(user)).containsExactly("C", "A", "B", "D");
    }

    @Test
    void orderMustListExactlyTheUsersProjects() {
        UUID user = newUser();
        String a = create(user, "A", twoProviders()).expect(201).str("$.id");
        String b = create(user, "B", twoProviders()).expect(201).str("$.id");
        UUID other = newUser();
        String foreign = create(other, "X", twoProviders()).expect(201).str("$.id");

        ApiResponse missing = put("/api/projects/order", body("ids", List.of(b)), asUser(user)).expect(400);
        put("/api/projects/order", body("ids", List.of(b, a, foreign)), asUser(user)).expect(400);
        put("/api/projects/order", body("ids", List.of(b, b)), asUser(user)).expect(400);

        assertThat(missing.str("$.detail")).isEqualTo("The new order must list each of your projects once.");
        assertThat(dashboardNames(user)).containsExactly("A", "B");
        assertThat(dashboardNames(other)).containsExactly("X");
    }

    @Test
    void missingProjectGives404() {
        put("/api/projects/" + UUID.randomUUID(), project("X", twoProviders()), asUser(newUser())).expect(404);
    }

    @Test
    void errorsComeBackInTheRequestLanguage() {
        UUID user = newUser();

        assertThat(post("/api/projects", project("Shop", List.of("nope")), inPortuguese(asUser(user)))
                .expect(400).str("$.detail")).isEqualTo("Provedor desconhecido: nope.");
        assertThat(post("/api/projects", project("Shop", List.of("fake", "fake")), inPortuguese(asUser(user)))
                .expect(400).str("$.detail")).isEqualTo("Fake Cloud está conectado duas vezes.");
    }

    @Test
    void validationMessagesComeBackInTheRequestLanguage() {
        UUID user = newUser();

        ApiResponse english = post("/api/projects", project(" ", twoProviders()), asUser(user)).expect(400);
        ApiResponse portuguese = post("/api/projects", project(" ", twoProviders()), inPortuguese(asUser(user)))
                .expect(400);

        assertThat(english.str("$.detail")).contains("The project needs a name");
        assertThat(portuguese.str("$.detail")).contains("O projeto precisa de um nome");
    }

    @Test
    void missingProjectGives404InPortuguese() {
        ApiResponse r = delete("/api/projects/" + UUID.randomUUID(), inPortuguese(asUser(newUser()))).expect(404);

        assertThat(r.str("$.detail")).isEqualTo("Projeto não encontrado.");
    }

    @Test
    void blankNameGives400() {
        create(newUser(), " ", twoProviders()).expect(400);
    }

    @Test
    void deleteRemovesProvidersAndProductsInCascade() {
        UUID user = newUser();
        ApiResponse created = create(user, "Temporary", twoProviders()).expect(201);
        String connection = created.str("$.providers[0].id");
        jdbc.update("insert into provider_product (id, project_provider_id, product, name, position) "
                + "values (?::uuid, ?::uuid, 'run', 'Run', 0)", UUID.randomUUID().toString(), connection);

        delete("/api/projects/" + created.str("$.id"), asUser(user)).expect(204);

        assertThat(jdbc.queryForObject("select count(*) from project_provider where id = ?::uuid", Integer.class,
                connection)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from provider_product where project_provider_id = ?::uuid",
                Integer.class, connection)).isZero();
    }

    @Test
    void noProjectLimit() {
        UUID user = newUser();
        for (int i = 0; i < 25; i++) {
            create(user, "Project " + i, List.of()).expect(201);
        }

        assertThat(get("/api/projects", asUser(user)).size("$.projects")).isEqualTo(25);
    }

    @Test
    void withoutLoginGives401() {
        get("/api/projects", null).expect(401);
    }

    @Test
    void createSavesTheSchedule() {
        ApiResponse r = post("/api/projects", withSchedule("Shop", twoProviders(), daily("18:00", "06:00")),
                asUser(newUser())).expect(201);

        assertThat(r.str("$.schedule.type")).isEqualTo("DAILY");
        assertThat(r.list("$.schedule.dailyTimes")).containsExactly("06:00", "18:00");
        assertThat(r.str("$.schedule.timeZone")).isEqualTo("America/Sao_Paulo");
        assertThat(r.str("$.reportMode")).isEqualTo("CHANGES");
        assertThat(r.str("$.nextCheckAt")).isNotNull();
        assertThat(r.str("$.lastCheckAt")).isNull();
    }

    @Test
    void projectWithoutProvidersHasNoNextCheck() {
        ApiResponse r = create(newUser(), "Nothing to check", List.of()).expect(201);

        assertThat(r.str("$.nextCheckAt")).isNull();
        assertThat(r.list("$.providers")).isEmpty();
    }

    @Test
    void intervalOutsideTheListIs400() {
        rejects(every(45), "Choose one of the intervals: 15 min, 30 min, 1 h, 2 h, 6 h or 12 h.",
                "Escolha um dos intervalos: 15 min, 30 min, 1 h, 2 h, 6 h ou 12 h.");
    }

    @Test
    void dailyTimesRules() {
        String english = "Choose 1 to 6 different times, in steps of 5 minutes.";
        String portuguese = "Escolha de 1 a 6 horários diferentes, de 5 em 5 minutos.";
        rejects(daily(), english, portuguese);
        rejects(daily("01:00", "02:00", "03:00", "04:00", "05:00", "06:00", "07:00"), english, portuguese);
        rejects(daily("06:07"), english, portuguese);
        rejects(daily("25:00"), english, portuguese);
        rejects(daily("06:00", "06:00"), english, portuguese);
    }

    @Test
    void unknownTimeZoneIs400() {
        rejects(body("type", "INTERVAL", "intervalMinutes", 60, "dailyTimes", null, "timeZone", "Mars/Base"),
                "Unknown time zone.", "Fuso horário desconhecido.");
    }

    @Test
    void editChangesTheSchedule() {
        UUID user = newUser();
        String id = create(user, "Shop", twoProviders()).expect(201).str("$.id");

        ApiResponse r = put("/api/projects/" + id, withSchedule("Shop", twoProviders(), every(15)), asUser(user))
                .expect(200);

        assertThat(r.str("$.schedule.type")).isEqualTo("INTERVAL");
        assertThat(r.str("$.schedule.intervalMinutes")).isEqualTo("15");
        assertThat(r.list("$.schedule.dailyTimes")).isEmpty();
    }

    @Test
    void reportModeEndpoint() {
        UUID owner = newUser();
        String id = create(owner, "Shop", twoProviders()).expect(201).str("$.id");
        String path = "/api/projects/" + id + "/report-mode";

        ApiResponse r = put(path, body("reportMode", "ALWAYS"), asUser(owner)).expect(200);
        assertThat(r.str("$.reportMode")).isEqualTo("ALWAYS");
        assertThat(get("/api/projects", asUser(owner)).str("$.projects[0].reportMode")).isEqualTo("ALWAYS");

        put(path, body("reportMode", "ALWAYS"), asUser(newUser())).expect(404);
        put(path, body("reportMode", null), asUser(owner)).expect(400);
        perform(MockMvcRequestBuilders.put(path).with(oauth2Login().attributes(a -> a.put(CurrentUser.ATTRIBUTE,
                owner.toString()))).contentType(MediaType.APPLICATION_JSON).content("{\"reportMode\":\"CHANGES\"}"))
                .expect(403);
    }

    @Test
    void dashboardHasNoGlobalLastCheck() {
        UUID user = newUser();
        create(user, "Shop", twoProviders()).expect(201);

        ApiResponse r = get("/api/projects", asUser(user)).expect(200);

        Map<String, Object> root = r.read("$");
        assertThat(root).containsOnlyKeys("projects");
    }
}
