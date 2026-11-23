package com.leonycosta.ward.check;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

// One run of a component: a first attempt and, if it failed, a retry right away. Both failing = down.
// A change (went down / came back) is what the CHANGES report mode sends.
class StatusRuleTest {

    private static final Instant T0 = Instant.parse("2026-11-21T08:00:00Z"); // 05:00 in São Paulo

    private final StatusRule rule = new StatusRule();

    private static Instant min(int minutes) {
        return T0.plus(Duration.ofMinutes(minutes));
    }

    private static CheckResult ok(Instant at, long latency) {
        return new CheckResult(true, 200, null, latency, at);
    }

    private static CheckResult failure(Instant at, int http, String error) {
        return new CheckResult(false, http, error, 120, at);
    }

    @Test
    void upAtFirstAttempt() {
        Outcome o = rule.decide(ComponentState.initial(null, null), ok(T0, 80), null);

        assertThat(o.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(o.next().latencyMs()).isEqualTo(80);
        assertThat(o.record()).contains(ComponentStatus.UP);
        assertThat(o.change()).isEqualTo(Change.NONE);
    }

    @Test
    void blipIsUp() {
        Outcome o = rule.decide(ComponentState.initial(ComponentStatus.UP, null),
                failure(T0, 503, null), ok(min(0).plusSeconds(5), 95));

        assertThat(o.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(o.next().httpStatus()).isEqualTo(200);
        assertThat(o.next().latencyMs()).isEqualTo(95);
        assertThat(o.change()).isEqualTo(Change.NONE);
        assertThat(o.record()).isEmpty();
    }

    @Test
    void twoFailuresAreDown() {
        Outcome o = rule.decide(ComponentState.initial(ComponentStatus.UP, null),
                failure(T0, 503, null), failure(T0.plusSeconds(5), 502, "bad gateway"));

        assertThat(o.next().status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(o.record()).contains(ComponentStatus.DOWN);
        assertThat(o.change()).isEqualTo(Change.WENT_DOWN);
        assertThat(o.next().downSince()).isEqualTo(T0);
        assertThat(o.next().httpStatus()).isEqualTo(502);
        assertThat(o.next().error()).isEqualTo("bad gateway");
        assertThat(o.next().lastRecorded()).isEqualTo(ComponentStatus.DOWN);
    }

    @Test
    void firstRecordDownCountsAsWentDown() {
        Outcome o = rule.decide(ComponentState.initial(null, null),
                failure(T0, 503, null), failure(T0.plusSeconds(5), 503, null));

        assertThat(o.change()).isEqualTo(Change.WENT_DOWN);
        assertThat(o.record()).contains(ComponentStatus.DOWN);
    }

    @Test
    void stillDownIsNoChange() {
        ComponentState down = rule.decide(ComponentState.initial(ComponentStatus.UP, null),
                failure(T0, 503, null), failure(T0.plusSeconds(5), 503, null)).next();

        Outcome o = rule.decide(down, failure(min(60), 503, null), failure(min(60).plusSeconds(5), 503, null));

        assertThat(o.next().status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(o.change()).isEqualTo(Change.NONE);
        assertThat(o.record()).isEmpty();
        assertThat(o.next().downSince()).isEqualTo(T0);
    }

    @Test
    void cameBack() {
        ComponentState down = new ComponentState(ComponentStatus.DOWN, 503, null, 120L, min(60), T0,
                ComponentStatus.DOWN);

        Outcome o = rule.decide(down, ok(min(120), 90), null);

        assertThat(o.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(o.change()).isEqualTo(Change.CAME_BACK);
        assertThat(o.record()).contains(ComponentStatus.UP);
        assertThat(o.downFor()).isEqualTo(Duration.ofHours(2));
        assertThat(o.next().downSince()).isNull();
    }

    @Test
    void restartWhileDown() {
        Outcome o = rule.decide(ComponentState.initial(ComponentStatus.DOWN, T0),
                failure(min(60), 503, null), failure(min(60).plusSeconds(5), 503, null));

        assertThat(o.change()).isEqualTo(Change.NONE);
        assertThat(o.record()).isEmpty();
        assertThat(o.next().downSince()).isEqualTo(T0);
    }

    @Test
    void initialIsChecking() {
        assertThat(ComponentState.initial(null, null).status()).isEqualTo(ComponentStatus.CHECKING);
        assertThat(Optional.ofNullable(ComponentState.initial(null, null).lastRecorded())).isEmpty();
    }
}
