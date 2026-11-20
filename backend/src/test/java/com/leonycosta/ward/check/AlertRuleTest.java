package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

// When a component is considered down, when to alert and what to record in the database.
// Rule: 2 failures in a row = down + a DOWN alert; the first good response after that = a RECOVERED alert.
class AlertRuleTest {

    private static final Instant T0 = Instant.parse("2026-11-19T13:00:00Z");

    private final AlertRule rule = new AlertRule();

    private static CheckResult ok(Instant at) {
        return new CheckResult(true, 200, null, 80, at);
    }

    private static CheckResult failure(Instant at) {
        return new CheckResult(false, 503, null, 120, at);
    }

    private static Instant min(int minutes) {
        return T0.plus(Duration.ofMinutes(minutes));
    }

    private static ComponentState fresh() {
        return ComponentState.initial(false, null, false);
    }

    // applies a sequence of results and returns the last decision
    private Decision apply(ComponentState start, CheckResult... results) {
        ComponentState state = start;
        Decision d = null;
        for (CheckResult r : results) {
            d = rule.decide(state, r);
            state = d.next();
        }
        return d;
    }

    @Test
    void firstGoodResponseOfANewComponentRecordsUp() {
        Decision d = rule.decide(fresh(), ok(T0));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(d.next().httpStatus()).isEqualTo(200);
        assertThat(d.next().latencyMs()).isEqualTo(80);
        assertThat(d.next().checkedAt()).isEqualTo(T0);
        assertThat(d.alert()).isEmpty();
        assertThat(d.record()).contains(ComponentStatus.UP);
    }

    @Test
    void successWithoutChangeRecordsNothingAndDoesNotAlert() {
        Decision d = apply(fresh(), ok(min(0)), ok(min(1)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(d.alert()).isEmpty();
        assertThat(d.record()).isEmpty();
    }

    @Test
    void successAfterRestartWithoutOutageRecordsNothing() {
        // there was already an UP event in the database: the restart is not a change
        Decision d = rule.decide(ComponentState.initial(false, null, true), ok(T0));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(d.record()).isEmpty();
    }

    @Test
    void firstFailureKeepsTheStatusAndDoesNotAlert() {
        Decision d = apply(fresh(), ok(min(0)), failure(min(1)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(d.next().consecutiveFailures()).isEqualTo(1);
        // the screen keeps showing the last good response until the outage is confirmed
        assertThat(d.next().httpStatus()).isEqualTo(200);
        assertThat(d.next().checkedAt()).isEqualTo(min(1));
        assertThat(d.alert()).isEmpty();
        assertThat(d.record()).isEmpty();
    }

    @Test
    void firstFailureRightAfterStartKeepsChecking() {
        Decision d = rule.decide(fresh(), failure(T0));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.CHECKING);
        assertThat(d.alert()).isEmpty();
    }

    @Test
    void secondFailureGoesDownAlertsAndRecordsDown() {
        Decision d = apply(fresh(), ok(min(0)), failure(min(1)), failure(min(2)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(d.next().outageAlerted()).isTrue();
        assertThat(d.next().httpStatus()).isEqualTo(503);
        // the outage started at the first failure
        assertThat(d.next().downSince()).isEqualTo(min(1));
        assertThat(d.alert()).contains(AlertType.DOWN);
        assertThat(d.record()).contains(ComponentStatus.DOWN);
    }

    @Test
    void thirdFailureDoesNotAlertAgain() {
        Decision d = apply(fresh(), failure(min(0)), failure(min(1)), failure(min(2)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(d.next().consecutiveFailures()).isEqualTo(3);
        assertThat(d.alert()).isEmpty();
        assertThat(d.record()).isEmpty();
    }

    @Test
    void oneFailureAndBackDoesNotAlert() {
        Decision d = apply(fresh(), ok(min(0)), failure(min(1)), ok(min(2)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(d.next().consecutiveFailures()).isZero();
        assertThat(d.alert()).isEmpty();
        assertThat(d.record()).isEmpty();
    }

    @Test
    void recoveryAfterOutageAlertsRecoveredWithDowntime() {
        // first failure at 10:00 (13:00 UTC), outage confirmed at 10:01, back at 10:07
        Decision d = apply(fresh(), failure(min(0)), failure(min(1)), failure(min(4)), ok(min(7)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.UP);
        assertThat(d.next().outageAlerted()).isFalse();
        assertThat(d.next().downSince()).isNull();
        assertThat(d.alert()).contains(AlertType.RECOVERED);
        assertThat(d.downFor()).isEqualTo(Duration.ofMinutes(7));
        assertThat(d.record()).contains(ComponentStatus.UP);
    }

    @Test
    void stateLoadedWithAlertedOutageDoesNotAlertDownAgain() {
        // Ward restarted during an outage already alerted (last event in the database: DOWN)
        ComponentState afterRestart = ComponentState.initial(true, min(0), true);

        Decision d = apply(afterRestart, failure(min(10)), failure(min(11)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(d.alert()).isEmpty();
        assertThat(d.record()).isEmpty();
    }

    @Test
    void stateLoadedWithAlertedOutageShowsDownOnTheFirstFailure() {
        Decision d = rule.decide(ComponentState.initial(true, min(0), true), failure(min(10)));

        assertThat(d.next().status()).isEqualTo(ComponentStatus.DOWN);
    }

    @Test
    void stateLoadedWithAlertedOutageAlertsRecovered() {
        Decision d = rule.decide(ComponentState.initial(true, min(0), true), ok(min(30)));

        assertThat(d.alert()).contains(AlertType.RECOVERED);
        assertThat(d.downFor()).isEqualTo(Duration.ofMinutes(30));
        assertThat(d.record()).contains(ComponentStatus.UP);
    }
}
