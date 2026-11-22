package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertService;
import com.leonycosta.ward.project.ReportMode;
import com.leonycosta.ward.project.Schedule;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The time a tick takes and the time recorded when a check does not finish normally (it hits the ceiling or fails
// with an exception). Unit tests of the tick, without Spring and without a database.
class CheckServiceTimingTest {

    private static MonitoredProject project(String url) {
        UUID projectId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        MonitoredComponent component = new MonitoredComponent(UUID.randomUUID(), "API", url, projectId, "Pack", ownerId);
        return new MonitoredProject(projectId, "Pack", ownerId, Schedule.defaults(), ReportMode.CHANGES,
                List.of(component));
    }

    // a tick where every project counts as just saved, so all of them run
    private static CheckService service(List<MonitoredProject> projects, Checker checker, StatusRule rule,
                                        Duration ceiling) {
        MonitoredComponentCache cache = mock(MonitoredComponentCache.class);
        when(cache.projects()).thenReturn(projects);
        when(cache.takeSaved()).thenReturn(Set.copyOf(projects.stream().map(MonitoredProject::projectId).toList()));
        StatusEventRepository events = mock(StatusEventRepository.class);
        when(events.findFirstByComponentIdAndUrlOrderByOccurredAtDesc(any(), any())).thenReturn(Optional.empty());
        return new CheckService(cache, new CurrentState(), checker, rule, events, mock(AlertService.class),
                Clock.systemUTC(), ceiling, Duration.ZERO);
    }

    private CheckResult resultReachingTheRule(Checker checker, Duration ceiling) {
        StatusRule rule = mock(StatusRule.class);
        when(rule.decide(any(), any(), any())).thenReturn(
                new Outcome(ComponentState.initial(null, null), Optional.empty(), Change.NONE, null));

        service(List.of(project("https://8.8.8.8/")), checker, rule, ceiling).tick();

        ArgumentCaptor<CheckResult> first = ArgumentCaptor.forClass(CheckResult.class);
        verify(rule).decide(any(), first.capture(), any());
        return first.getValue();
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void unexpectedFailureRecordsTheTimeItTook() {
        Checker broken = url -> {
            pause(300);
            throw new IllegalStateException("bug in the checker");
        };

        CheckResult r = resultReachingTheRule(broken, Duration.ofSeconds(5));

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("check error");
        assertThat(r.latencyMs()).isBetween(250L, 2000L);
    }

    @Test
    void hittingTheCeilingRecordsTheTimeItWaited() {
        Checker slow = url -> {
            pause(3000);
            return new CheckResult(true, 200, null, 3000, Instant.now());
        };

        CheckResult r = resultReachingTheRule(slow, Duration.ofMillis(300));

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("timed out");
        assertThat(r.latencyMs()).isBetween(250L, 2000L);
    }

    @Test
    void projectsRunInParallel() {
        Checker oneSecond = url -> {
            pause(1000);
            return new CheckResult(true, 200, null, 1000, Instant.now());
        };
        CheckService service = service(List.of(project("https://8.8.8.8/a"), project("https://8.8.4.4/b")),
                oneSecond, new StatusRule(), Duration.ofSeconds(5));

        long start = System.nanoTime();
        assertThat(service.tick()).hasValue(2);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1800));
    }
}
