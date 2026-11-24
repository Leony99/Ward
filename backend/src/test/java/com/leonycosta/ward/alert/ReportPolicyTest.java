package com.leonycosta.ward.alert;

import org.junit.jupiter.api.Test;

import static com.leonycosta.ward.project.ReportMode.ALWAYS;
import static com.leonycosta.ward.project.ReportMode.CHANGES;
import static org.assertj.core.api.Assertions.assertThat;

// Whether a run's report goes out: ALWAYS on every scheduled run; CHANGES only when something went down or came
// back. Right after saving, on the warm-up after a restart and on "check now", only a change goes out, whatever the
// mode.
class ReportPolicyTest {

    @Test
    void alwaysSendsOnScheduledRunsEvenWithoutChange() {
        assertThat(ReportPolicy.shouldSend(ALWAYS, RunReason.SCHEDULED, false)).isTrue();
    }

    @Test
    void savingWithoutChangeSendsNothingEvenInAlways() {
        assertThat(ReportPolicy.shouldSend(ALWAYS, RunReason.SAVED, false)).isFalse();
    }

    @Test
    void warmUpWithoutChangeSendsNothingEvenInAlways() {
        assertThat(ReportPolicy.shouldSend(ALWAYS, RunReason.WARMUP, false)).isFalse();
    }

    @Test
    void checkingNowWithoutChangeSendsNothingEvenInAlways() {
        assertThat(ReportPolicy.shouldSend(ALWAYS, RunReason.MANUAL, false)).isFalse();
    }

    @Test
    void changesModeWithoutChangeSendsNothing() {
        assertThat(ReportPolicy.shouldSend(CHANGES, RunReason.SCHEDULED, false)).isFalse();
        assertThat(ReportPolicy.shouldSend(CHANGES, RunReason.SAVED, false)).isFalse();
    }

    @Test
    void aChangeIsAlwaysSent() {
        for (RunReason reason : RunReason.values()) {
            assertThat(ReportPolicy.shouldSend(CHANGES, reason, true)).as(reason.name()).isTrue();
            assertThat(ReportPolicy.shouldSend(ALWAYS, reason, true)).as(reason.name()).isTrue();
        }
    }
}
