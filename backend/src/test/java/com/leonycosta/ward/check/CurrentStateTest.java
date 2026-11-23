package com.leonycosta.ward.check;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// CurrentState remembers which components were "forgotten" (removed or with a new address) so a running cycle
// discards their results. That memory is only useful until the end of the next cycle: after that, it is dropped.
class CurrentStateTest {

    @Test
    void forgottenBeforeTheCycleLeavesTheListAtItsEnd() {
        CurrentState state = new CurrentState();
        state.forget(List.of(UUID.randomUUID(), UUID.randomUUID()));

        long cycleStart = state.generation();
        state.clearForgottenUpTo(cycleStart);

        assertThat(state.forgottenCount()).isZero();
    }

    @Test
    void forgottenDuringTheCycleStillCountsForIt() {
        CurrentState state = new CurrentState();
        UUID component = UUID.randomUUID();
        long cycleStart = state.generation();

        state.forget(List.of(component));
        state.clearForgottenUpTo(cycleStart);

        assertThat(state.forgottenSince(component, cycleStart)).isTrue();
        assertThat(state.forgottenCount()).isEqualTo(1);
    }

    @Test
    void doesNotSaveStateOfAComponentForgottenAfterTheCycleStarted() {
        CurrentState state = new CurrentState();
        UUID component = UUID.randomUUID();
        long cycleStart = state.generation();
        // the person changes the component's address while the cycle was still checking the old one
        state.forget(List.of(component));

        boolean saved = state.saveUnlessForgotten(component, ComponentState.initial(ComponentStatus.DOWN, null), cycleStart);

        assertThat(saved).isFalse();
        assertThat(state.of(component)).isEmpty();
    }

    @Test
    void savesStateOfAComponentThatWasNotForgotten() {
        CurrentState state = new CurrentState();
        UUID component = UUID.randomUUID();
        long cycleStart = state.generation();

        boolean saved = state.saveUnlessForgotten(component, ComponentState.initial(null, null), cycleStart);

        assertThat(saved).isTrue();
        assertThat(state.of(component)).isPresent();
    }

    @Test
    void forgettingAndSavingAtTheSameTimeNeverLeavesStaleState() throws Exception {
        // many times: one thread saves (the cycle) while another forgets (the project edit)
        for (int i = 0; i < 2000; i++) {
            CurrentState state = new CurrentState();
            UUID component = UUID.randomUUID();
            long cycleStart = state.generation();
            Thread edit = Thread.ofVirtual().start(() -> state.forget(List.of(component)));
            state.saveUnlessForgotten(component, ComponentState.initial(ComponentStatus.DOWN, null), cycleStart);
            edit.join();

            // after both, the component was forgotten: no state of it may remain
            assertThat(state.of(component)).as("round %d", i).isEmpty();
        }
    }

    @Test
    void manyCyclesDoNotAccumulate() {
        CurrentState state = new CurrentState();
        for (int i = 0; i < 1000; i++) {
            long cycleStart = state.generation();
            state.forget(List.of(UUID.randomUUID()));
            state.clearForgottenUpTo(cycleStart);
        }

        // only the last one (forgotten during the last cycle) is still kept
        assertThat(state.forgottenCount()).isEqualTo(1);
    }
}
