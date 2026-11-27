package com.leonycosta.ward.provider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// The word rule for a state no table knows: failed, in error or stopped (even on purpose, Leony) = down; on its way
// somewhere (creating, updating, under maintenance) = a warning; anything else = up, since Ward does not invent alarms.
class StateWordsTest {

    @ParameterizedTest
    @CsvSource({
            "RUNNING, UP", "READY, UP", "ACTIVE, UP", "RUNNABLE, UP", "ENABLED, UP", "SERVING, UP",
            "FAILED, DOWN", "ERROR, DOWN", "UPDATE_FAILED, DOWN", "STOPPED, DOWN", "TERMINATED, DOWN",
            "SUSPENDED, DOWN", "PAUSED, DOWN", "USER_DISABLED, DOWN", "JOB_STATE_CANCELLED, DOWN", "OFFLINE, DOWN",
            "CREATING, WARNING", "UPDATING, WARNING", "MAINTENANCE, WARNING", "PERFORMING_MAINTENANCE, WARNING",
            "REPAIRING, WARNING", "DEGRADED, WARNING", "DEPLOY_IN_PROGRESS, WARNING", "FAILING_OVER, WARNING",
            "PENDING_CREATE, WARNING", "STOPPING, WARNING",
            "SOMETHING_NEW, UP", "running, UP", "failed, DOWN"
    })
    void aStateIsReadByItsWords(String state, ProductStatus status) {
        assertThat(StateWords.of(state)).isEqualTo(status);
    }

    @Test
    void anEmptyStateIsUp() {
        assertThat(StateWords.of("")).isEqualTo(ProductStatus.UP);
        assertThat(StateWords.of(null)).isEqualTo(ProductStatus.UP);
    }
}
