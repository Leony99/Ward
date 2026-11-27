package com.leonycosta.ward.provider.neon;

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

// Layer 1 of a Neon check: neonstatus.com, read through status.io's public API, against a fake page. Only the
// "Database Connectivity" component counts, in the container of the database's region.
class NeonStatusPageTest {

    private MockWebServer page;
    private NeonStatusPage statusPage;
    private volatile String components = "[]";
    private volatile int code = 200;
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        page = new MockWebServer();
        page.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                calls.incrementAndGet();
                if (!request.getUrl().encodedPath().equals("/1.0/status/page-id")) {
                    return new MockResponse.Builder().code(404).build();
                }
                return new MockResponse.Builder().code(code).addHeader("Content-Type", "application/json")
                        .body("{\"result\":{\"status_overall\":{},\"status\":" + components + ",\"incidents\":[],"
                                + "\"maintenance\":{\"active\":[],\"upcoming\":[]}}}").build();
            }
        });
        page.start();
        statusPage = new NeonStatusPage(page.url("/1.0/status/page-id").toString(), RestClient.builder().build(),
                Clock.systemUTC());
    }

    @AfterEach
    void stop() {
        page.close();
    }

    // a component with one container per "region:code:status" entry
    private static String component(String name, String... containers) {
        StringBuilder c = new StringBuilder();
        for (String entry : containers) {
            String[] p = entry.split(":");
            if (!c.isEmpty()) {
                c.append(',');
            }
            c.append("{\"name\":\"").append(p[0]).append("\",\"status_code\":").append(p[1])
                    .append(",\"status\":\"").append(p[2]).append("\"}");
        }
        return "{\"name\":\"" + name + "\",\"containers\":[" + c + "]}";
    }

    private ProductStatus statusOf(String region) {
        return statusPage.notice("Database Connectivity", region).map(NeonStatusPage.Notice::status).orElse(null);
    }

    @Test
    void operationalIsNothing() {
        components = "[" + component("Database Connectivity", "AWS sa-east-1:100:Operational") + "]";

        assertThat(statusPage.notice("Database Connectivity", "sa-east-1")).isEmpty();
    }

    @Test
    void degradedIsAWarningNamingComponentAndRegion() {
        components = "[" + component("Database Connectivity", "AWS sa-east-1:300:Degraded Performance") + "]";

        assertThat(statusOf("sa-east-1")).isEqualTo(ProductStatus.WARNING);
        assertThat(statusPage.notice("Database Connectivity", "sa-east-1").orElseThrow().description())
                .isEqualTo("Database Connectivity (AWS sa-east-1): Degraded Performance");
    }

    @Test
    void maintenanceAndSecurityEventAreWarnings() {
        components = "[" + component("Database Connectivity",
                "AWS sa-east-1:200:Planned Maintenance", "AWS us-east-1:600:Security Event") + "]";

        assertThat(statusOf("sa-east-1")).isEqualTo(ProductStatus.WARNING);
        assertThat(statusOf("us-east-1")).isEqualTo(ProductStatus.WARNING);
    }

    @Test
    void disruptionIsDown() {
        components = "[" + component("Database Connectivity",
                "AWS sa-east-1:400:Partial Service Disruption", "AWS us-east-1:500:Service Disruption") + "]";

        assertThat(statusOf("sa-east-1")).isEqualTo(ProductStatus.DOWN);
        assertThat(statusOf("us-east-1")).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void regionMatchesIgnoringCaseAndDashes() {
        components = "[" + component("Database Connectivity", "AWS US-East-2:500:Service Disruption",
                "Azure eastus2:300:Degraded Performance") + "]";

        assertThat(statusOf("us-east-2")).isEqualTo(ProductStatus.DOWN);
        assertThat(statusOf("azure-eastus2")).isEqualTo(ProductStatus.WARNING);
    }

    @Test
    void eachComponentIsReadOnItsOwn() {
        components = "[" + component("Managed Better Auth", "AWS sa-east-1:500:Service Disruption") + ","
                + component("Database Connectivity", "AWS sa-east-1:100:Operational") + "]";

        assertThat(statusPage.notice("Database Connectivity", "sa-east-1")).isEmpty();
        assertThat(statusPage.notice("Managed Better Auth", "sa-east-1").orElseThrow().status()).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void anUnknownRegionOrAFailingPageIsNothing() {
        components = "[" + component("Database Connectivity", "AWS sa-east-1:500:Service Disruption") + "]";
        assertThat(statusPage.notice("Database Connectivity", "eu-west-9")).isEmpty();
        assertThat(statusPage.notice("Database Connectivity", null)).isEmpty();

        NeonStatusPage failing = new NeonStatusPage(page.url("/nope").toString(), RestClient.builder().build(),
                Clock.systemUTC());
        assertThat(failing.notice("Database Connectivity", "sa-east-1")).isEmpty();
    }

    @Test
    void cachedForAMinute() {
        statusPage.notice("Database Connectivity", "sa-east-1");
        statusPage.notice("Database Connectivity", "us-east-1");

        assertThat(calls.get()).isEqualTo(1);
    }
}
