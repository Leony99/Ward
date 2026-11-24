package com.leonycosta.ward.project;

import com.leonycosta.ward.auth.CurrentUser;
import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;

// Projects and their components: create, list, edit and delete, always only the user's own.
// The test URLs use public IPs written directly, so the SSRF guard does not need to query DNS.
class ProjectTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private static Map<String, Object> component(String name, String provider, String url) {
        return body("name", name, "providerLabel", provider, "url", url);
    }

    private static Map<String, Object> componentWithId(String id, String name, String url) {
        return body("id", id, "name", name, "providerLabel", null, "url", url);
    }

    private static Map<String, Object> project(String name, List<Map<String, Object>> components) {
        return withSchedule(name, components, defaultSchedule());
    }

    private static Map<String, Object> withSchedule(String name, List<Map<String, Object>> components,
                                                    Map<String, Object> schedule) {
        return body("name", name, "description", "Clothing store", "components", components, "schedule", schedule);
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
        Map<String, Object> body = withSchedule("Pack", threeComponents(), schedule);

        assertThat(post("/api/projects", body, asUser(user)).expect(400).str("$.detail")).isEqualTo(english);
        assertThat(post("/api/projects", body, inPortuguese(asUser(user))).expect(400).str("$.detail"))
                .isEqualTo(portuguese);
    }

    private ApiResponse create(UUID user, String name, List<Map<String, Object>> components) {
        return post("/api/projects", project(name, components), asUser(user));
    }

    private static List<Map<String, Object>> threeComponents() {
        return List.of(
                component("Site", "Cloudflare Workers", "https://8.8.8.8/"),
                component("Pack API", "Google Cloud Run", "https://8.8.4.4/actuator/health/liveness"),
                component("PostgreSQL", "Neon", null));
    }

    @Test
    void createsProjectWithComponentsInOrder() {
        UUID user = newUser();

        ApiResponse r = create(user, "Pack", threeComponents()).expect(201);

        assertThat(r.str("$.id")).isNotBlank();
        assertThat(r.str("$.name")).isEqualTo("Pack");
        assertThat(r.str("$.description")).isEqualTo("Clothing store");
        assertThat(r.list("$.components[*].name")).containsExactly("Site", "Pack API", "PostgreSQL");
        assertThat(r.list("$.components[*].position")).containsExactly("0", "1", "2");
        assertThat(r.str("$.components[1].providerLabel")).isEqualTo("Google Cloud Run");
    }

    @Test
    void listsOnlyTheUsersProjects() {
        UUID owner = newUser();
        UUID other = newUser();
        create(owner, "Owner's", threeComponents()).expect(201);
        create(other, "Other's", threeComponents()).expect(201);

        ApiResponse r = get("/api/projects", asUser(owner)).expect(200);

        assertThat(r.list("$.projects[*].name")).containsExactly("Owner's");
        assertThat(r.list("$.projects[0].components[*].name")).containsExactly("Site", "Pack API", "PostgreSQL");
    }

    @Test
    void anotherUsersProjectGives404OnPutAndDelete() {
        UUID owner = newUser();
        UUID intruder = newUser();
        String id = create(owner, "Private", threeComponents()).expect(201).str("$.id");

        put("/api/projects/" + id, project("Hijacked", threeComponents()), asUser(intruder)).expect(404);
        delete("/api/projects/" + id, asUser(intruder)).expect(404);

        assertThat(get("/api/projects", asUser(owner)).list("$.projects[*].name")).containsExactly("Private");
    }

    // ------------------------------------------------------------------ order (dragging the cards)

    private List<String> dashboardNames(UUID user) {
        return get("/api/projects", asUser(user)).expect(200).list("$.projects[*].name");
    }

    @Test
    void newProjectsGoToTheEnd() {
        UUID user = newUser();
        create(user, "A", threeComponents()).expect(201);
        create(user, "B", threeComponents()).expect(201);
        create(user, "C", threeComponents()).expect(201);

        assertThat(dashboardNames(user)).containsExactly("A", "B", "C");
    }

    @Test
    void savedOrderIsTheDashboardOrder() {
        UUID user = newUser();
        String a = create(user, "A", threeComponents()).expect(201).str("$.id");
        String b = create(user, "B", threeComponents()).expect(201).str("$.id");
        String c = create(user, "C", threeComponents()).expect(201).str("$.id");

        put("/api/projects/order", body("ids", List.of(c, a, b)), asUser(user)).expect(204);
        create(user, "D", threeComponents()).expect(201);

        assertThat(dashboardNames(user)).containsExactly("C", "A", "B", "D");
    }

    @Test
    void orderMustListExactlyTheUsersProjects() {
        UUID user = newUser();
        String a = create(user, "A", threeComponents()).expect(201).str("$.id");
        String b = create(user, "B", threeComponents()).expect(201).str("$.id");
        UUID other = newUser();
        String foreign = create(other, "X", threeComponents()).expect(201).str("$.id");

        ApiResponse missing = put("/api/projects/order", body("ids", List.of(b)), asUser(user)).expect(400);
        put("/api/projects/order", body("ids", List.of(b, a, foreign)), asUser(user)).expect(400);
        put("/api/projects/order", body("ids", List.of(b, b)), asUser(user)).expect(400);

        assertThat(missing.str("$.detail")).isEqualTo("The new order must list each of your projects once.");
        assertThat(dashboardNames(user)).containsExactly("A", "B");
        assertThat(dashboardNames(other)).containsExactly("X");
    }

    @Test
    void missingProjectGives404() {
        put("/api/projects/" + UUID.randomUUID(), project("X", threeComponents()), asUser(newUser())).expect(404);
    }

    @Test
    void initialStatusDependsOnHavingAnAddress() {
        ApiResponse r = create(newUser(), "Pack", threeComponents()).expect(201);

        assertThat(r.list("$.components[*].status")).containsExactly("CHECKING", "CHECKING", "UNMONITORED");
    }

    @Test
    void blankUrlBecomesUnmonitored() {
        ApiResponse r = create(newUser(), "Pack", List.of(component("Database", "Neon", "   "))).expect(201);

        assertThat(r.str("$.components[0].url")).isNull();
        assertThat(r.str("$.components[0].status")).isEqualTo("UNMONITORED");
    }

    @Test
    void editKeepsIdsOfRemainingComponentsAndRemovesTheOnesThatLeft() {
        UUID user = newUser();
        ApiResponse created = create(user, "Pack", threeComponents()).expect(201);
        String projectId = created.str("$.id");
        String siteId = created.str("$.components[0].id");
        String apiId = created.str("$.components[1].id");
        String dbId = created.str("$.components[2].id");

        // the API moves to the top, the site is renamed, the database leaves and a new component comes in
        ApiResponse r = put("/api/projects/" + projectId, project("Pack 2", List.of(
                componentWithId(apiId, "Pack API", "https://8.8.4.4/actuator/health/liveness"),
                componentWithId(siteId, "Store", "https://8.8.8.8/"),
                component("Queue", "Cloud Tasks", null))), asUser(user)).expect(200);

        assertThat(r.str("$.name")).isEqualTo("Pack 2");
        assertThat(r.list("$.components[*].id")).startsWith(apiId, siteId).doesNotContain(dbId).hasSize(3);
        assertThat(r.list("$.components[*].name")).containsExactly("Pack API", "Store", "Queue");
        assertThat(jdbc.queryForObject("select count(*) from component where id = ?::uuid", Integer.class, dbId)).isZero();
    }

    @Test
    void componentOfAnotherProjectOnPutGives400() {
        UUID user = newUser();
        String otherProjectsId = create(user, "A", threeComponents()).expect(201).str("$.components[0].id");
        String projectB = create(user, "B", threeComponents()).expect(201).str("$.id");

        put("/api/projects/" + projectB, project("B", List.of(componentWithId(otherProjectsId, "Stolen", null))),
                asUser(user)).expect(400);
    }

    @Test
    void elevenComponentsGive400() {
        List<Map<String, Object>> components = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            components.add(component("Component " + i, null, null));
        }

        ApiResponse r = create(newUser(), "Big", components).expect(400);

        assertThat(r.str("$.detail")).contains("10");
    }

    @Test
    void tenComponentsPass() {
        List<Map<String, Object>> components = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            components.add(component("Component " + i, null, null));
        }

        create(newUser(), "At the limit", components).expect(201);
    }

    @Test
    void blockedUrlGives400AndNamesTheComponent() {
        ApiResponse r = create(newUser(), "SSRF",
                List.of(component("Metadata", null, "http://169.254.169.254/computeMetadata/v1/"))).expect(400);

        assertThat(r.str("$.detail")).contains("Metadata");
    }

    @Test
    void errorsComeBackInTheRequestLanguage() {
        UUID user = newUser();
        List<Map<String, Object>> blocked = List.of(component("Metadata", null, "http://169.254.169.254/"));

        ApiResponse english = post("/api/projects", project("SSRF", blocked), asUser(user)).expect(400);
        ApiResponse portuguese = post("/api/projects", project("SSRF", blocked), inPortuguese(asUser(user))).expect(400);

        assertThat(english.str("$.detail")).isEqualTo("Component \"Metadata\": invalid or blocked address. "
                + "Use a public address starting with http:// or https://.");
        assertThat(portuguese.str("$.detail")).isEqualTo("Parte \"Metadata\": endereço inválido ou bloqueado. "
                + "Use um endereço público começando com http:// ou https://.");
    }

    @Test
    void validationMessagesComeBackInTheRequestLanguage() {
        UUID user = newUser();

        ApiResponse english = post("/api/projects", project(" ", threeComponents()), asUser(user)).expect(400);
        ApiResponse portuguese = post("/api/projects", project(" ", threeComponents()), inPortuguese(asUser(user)))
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
    void urlWithoutSchemeGives400() {
        create(newUser(), "No scheme", List.of(component("Site", null, "pack.com.br"))).expect(400);
    }

    @Test
    void blankNameGives400() {
        create(newUser(), " ", threeComponents()).expect(400);
        create(newUser(), "Ok", List.of(component("", null, null))).expect(400);
    }

    @Test
    void deleteRemovesComponentsInCascade() {
        UUID user = newUser();
        ApiResponse created = create(user, "Temporary", threeComponents()).expect(201);

        delete("/api/projects/" + created.str("$.id"), asUser(user)).expect(204);

        assertThat(get("/api/projects", asUser(user)).size("$.projects")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from component where id = ?::uuid", Integer.class,
                created.str("$.components[0].id"))).isZero();
    }

    @Test
    void noProjectLimit() {
        UUID user = newUser();
        for (int i = 0; i < 25; i++) {
            create(user, "Project " + i, List.of(component("Site", null, null))).expect(201);
        }

        assertThat(get("/api/projects", asUser(user)).size("$.projects")).isEqualTo(25);
    }

    @Test
    void withoutLoginGives401() {
        get("/api/projects", null).expect(401);
    }

    @Test
    void createSavesTheSchedule() {
        ApiResponse r = post("/api/projects", withSchedule("Pack", threeComponents(), daily("18:00", "06:00")),
                asUser(newUser())).expect(201);

        assertThat(r.str("$.schedule.type")).isEqualTo("DAILY");
        assertThat(r.list("$.schedule.dailyTimes")).containsExactly("06:00", "18:00");
        assertThat(r.str("$.schedule.timeZone")).isEqualTo("America/Sao_Paulo");
        assertThat(r.str("$.reportMode")).isEqualTo("CHANGES");
        assertThat(r.str("$.nextCheckAt")).isNotNull();
        assertThat(r.str("$.lastCheckAt")).isNull();
    }

    @Test
    void projectWithoutUrlsHasNoNextCheck() {
        ApiResponse r = create(newUser(), "Nothing to check", List.of(component("Database", "Neon", null))).expect(201);

        assertThat(r.str("$.nextCheckAt")).isNull();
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
        String id = create(user, "Pack", threeComponents()).expect(201).str("$.id");

        ApiResponse r = put("/api/projects/" + id, withSchedule("Pack", threeComponents(), every(15)), asUser(user))
                .expect(200);

        assertThat(r.str("$.schedule.type")).isEqualTo("INTERVAL");
        assertThat(r.str("$.schedule.intervalMinutes")).isEqualTo("15");
        assertThat(r.list("$.schedule.dailyTimes")).isEmpty();
    }

    @Test
    void reportModeEndpoint() {
        UUID owner = newUser();
        String id = create(owner, "Pack", threeComponents()).expect(201).str("$.id");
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
        create(user, "Pack", threeComponents()).expect(201);

        ApiResponse r = get("/api/projects", asUser(user)).expect(200);

        Map<String, Object> root = r.read("$");
        assertThat(root).containsOnlyKeys("projects");
    }
}
