package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.ProductStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// CurrentState remembers which products were "forgotten" (left their provider, or the provider left the project) so a running cycle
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
        UUID product = UUID.randomUUID();
        long cycleStart = state.generation();

        state.forget(List.of(product));
        state.clearForgottenUpTo(cycleStart);

        assertThat(state.forgottenSince(product, cycleStart)).isTrue();
        assertThat(state.forgottenCount()).isEqualTo(1);
    }

    @Test
    void doesNotSaveStateOfAProductForgottenAfterTheCycleStarted() {
        CurrentState state = new CurrentState();
        UUID product = UUID.randomUUID();
        long cycleStart = state.generation();
        // the provider is removed from the project while the cycle was still checking it
        state.forget(List.of(product));

        boolean saved = state.saveUnlessForgotten(product, ProductState.initial(ProductStatus.DOWN, null), cycleStart);

        assertThat(saved).isFalse();
        assertThat(state.of(product)).isEmpty();
    }

    @Test
    void savesStateOfAProductThatWasNotForgotten() {
        CurrentState state = new CurrentState();
        UUID product = UUID.randomUUID();
        long cycleStart = state.generation();

        boolean saved = state.saveUnlessForgotten(product, ProductState.initial(null, null), cycleStart);

        assertThat(saved).isTrue();
        assertThat(state.of(product)).isPresent();
    }

    @Test
    void forgettingAndSavingAtTheSameTimeNeverLeavesStaleState() throws Exception {
        // many times: one thread saves (the cycle) while another forgets (the project edit)
        for (int i = 0; i < 2000; i++) {
            CurrentState state = new CurrentState();
            UUID product = UUID.randomUUID();
            long cycleStart = state.generation();
            Thread edit = Thread.ofVirtual().start(() -> state.forget(List.of(product)));
            state.saveUnlessForgotten(product, ProductState.initial(ProductStatus.DOWN, null), cycleStart);
            edit.join();

            // after both, the product was forgotten: no state of it may remain
            assertThat(state.of(product)).as("round %d", i).isEmpty();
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
