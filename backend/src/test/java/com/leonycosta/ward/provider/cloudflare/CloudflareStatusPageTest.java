package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.provider.ProductStatus;
import mockwebserver3.Dispatcher;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// Layer 1 of a Cloudflare check: Cloudflare's public status page (an Atlassian Statuspage summary.json), against a
// fake page. Only product components count (Workers, Pages, R2…); the data-centre components are ignored.
class CloudflareStatusPageTest {

    private MockWebServer page;
    private CloudflareStatusPage statusPage;
    private volatile String components = "[]";
    private volatile String incidents = "[]";
    private volatile int code = 200;
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        page = new MockWebServer();
        page.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                calls.incrementAndGet();
                if (!request.getUrl().encodedPath().equals("/api/v2/summary.json")) {
                    return new MockResponse.Builder().code(404).build();
                }
                return new MockResponse.Builder().code(code).addHeader("Content-Type", "application/json")
                        .body("{\"components\":" + components + ",\"incidents\":" + incidents + "}").build();
            }
        });
        page.start();
        statusPage = new CloudflareStatusPage(page.url("").toString().replaceAll("/$", ""), RestClient.builder().build(),
                Clock.systemUTC());
    }

    @AfterEach
    void stop() {
        page.close();
    }

    private static String component(String id, String name, String status) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"status\":\"" + status + "\"}";
    }

    private static String incident(String name, String impact, String status, String componentId) {
        return "{\"name\":\"" + name + "\",\"impact\":\"" + impact + "\",\"status\":\"" + status + "\","
                + "\"components\":[{\"id\":\"" + componentId + "\",\"name\":\"x\"}]}";
    }

    private ProductStatus statusOf(String component) {
        return statusPage.notice(component).map(CloudflareStatusPage.Notice::status).orElse(null);
    }

    @Test
    void anOutageOfTheProductIsDown() {
        components = "[" + component("w", "Workers", "major_outage") + "," + component("p", "Pages", "partial_outage") + "]";

        assertThat(statusOf("Workers")).isEqualTo(ProductStatus.DOWN);
        assertThat(statusOf("Pages")).isEqualTo(ProductStatus.DOWN);
        assertThat(statusPage.notice("Workers").orElseThrow().description()).isEqualTo("Workers: major outage");
    }

    @Test
    void degradedPerformanceOrMaintenanceIsAWarning() {
        components = "[" + component("w", "Workers", "degraded_performance") + ","
                + component("r", "R2", "under_maintenance") + "]";

        assertThat(statusOf("Workers")).isEqualTo(ProductStatus.WARNING);
        assertThat(statusOf("R2")).isEqualTo(ProductStatus.WARNING);
    }

    @Test
    void anOperationalProductHasNothing() {
        components = "[" + component("w", "Workers", "operational") + "]";

        assertThat(statusPage.notice("Workers")).isEmpty();
    }

    @Test
    void anOpenIncidentCountsByItsImpactEvenWhenTheComponentLooksFine() {
        components = "[" + component("w", "Workers", "operational") + "," + component("p", "Pages", "operational") + ","
                + component("d", "D1", "operational") + "]";
        incidents = "[" + incident("Workers failing in some regions", "critical", "investigating", "w") + ","
                + incident("Pages builds slow", "minor", "identified", "p") + ","
                + incident("D1 fixed", "major", "resolved", "d") + "]";

        assertThat(statusOf("Workers")).isEqualTo(ProductStatus.DOWN);
        assertThat(statusPage.notice("Workers").orElseThrow().description()).isEqualTo("Workers failing in some regions");
        assertThat(statusOf("Pages")).isEqualTo(ProductStatus.WARNING);
        assertThat(statusPage.notice("D1")).isEmpty();
    }

    @Test
    void theWorstOfTheComponentAndItsIncidentsWins() {
        components = "[" + component("w", "Workers", "degraded_performance") + "]";
        incidents = "[" + incident("Workers down", "major", "investigating", "w") + "]";

        assertThat(statusOf("Workers")).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void aDataCentreDownDoesNotTurnAProductRed() {
        components = "[" + component("w", "Workers", "operational") + ","
                + component("gru", "São Paulo, Brazil - (GRU)", "major_outage") + "]";

        assertThat(statusPage.notice("Workers")).isEmpty();
    }

    @Test
    void aPageThatDoesNotAnswerSkipsLayer1() {
        code = 500;

        assertThat(statusPage.notice("Workers")).isEmpty();
    }

    @Test
    void thePageIsReadOnceForChecksCloseTogether() {
        components = "[" + component("w", "Workers", "operational") + "]";

        statusPage.notice("Workers");
        statusPage.notice("Pages");

        assertThat(calls.get()).isEqualTo(1);
    }
}
