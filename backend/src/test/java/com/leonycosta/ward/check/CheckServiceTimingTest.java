package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The time recorded when a check does not finish normally (it hits the ceiling or fails with an exception).
// Unit test of the cycle, without Spring and without a database: what matters is the result that reaches the rule.
class CheckServiceTimingTest {

    private final MonitoredComponent component = new MonitoredComponent(UUID.randomUUID(), "API", "https://8.8.8.8/",
            UUID.randomUUID(), "Pack", UUID.randomUUID());

    private CheckResult resultReachingTheRule(Checker checker, Duration ceiling) {
        MonitoredComponentCache cache = mock(MonitoredComponentCache.class);
        when(cache.components()).thenReturn(List.of(component));
        AlertRule rule = mock(AlertRule.class);
        when(rule.decide(any(), any())).thenReturn(
                new Decision(ComponentState.initial(false, null, false), Optional.empty(), Optional.empty(), null));
        CheckService service = new CheckService(cache, new CurrentState(), checker, rule,
                mock(StatusEventRepository.class), mock(AlertService.class), Clock.systemUTC(), ceiling);

        service.checkAll();

        ArgumentCaptor<CheckResult> result = ArgumentCaptor.forClass(CheckResult.class);
        verify(rule).decide(any(), result.capture());
        return result.getValue();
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
}
