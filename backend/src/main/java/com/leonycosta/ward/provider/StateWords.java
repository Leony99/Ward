package com.leonycosta.ward.provider;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

// The colour of a resource's state when no table says it (a state a product's table does not list, or a type the
// catalog does not know), by the words in it ("UPDATE_FAILED" → FAILED):
//   down:    failed, in error, or stopped — even on purpose (Leony: the app cannot use it, so it is down);
//   warning: on its way somewhere (creating, updating, under maintenance, being repaired, degraded);
//   up:      anything else, READY / RUNNING / ACTIVE included: Ward does not invent an alarm from a word it does not know.
// Down wins over warning ("RUNNING_WITH_ERROR" is down).
public final class StateWords {

    private static final Set<String> DOWN = Set.of("FAILED", "FAILURE", "ERROR", "STOPPED", "TERMINATED", "SUSPENDED",
            "DISABLED", "PAUSED", "CANCELLED", "OFFLINE", "UNAVAILABLE", "BROKEN");

    private static final Set<String> WARNING = Set.of("DEGRADED", "REPAIRING", "MAINTENANCE", "UPDATING", "RECONCILING",
            "CREATING", "PROVISIONING", "STAGING", "STARTING", "STOPPING", "SUSPENDING", "RESUMING", "RESTORING",
            "DELETING", "PENDING", "DRAINING", "CANCELLING", "PROGRESS", "FAILING", "UPGRADING", "PROMOTING",
            "BOOTSTRAPPING", "IMPORTING", "EXPORTING", "REVERTING", "DEPROVISIONING");

    public static ProductStatus of(String state) {
        if (state == null || state.isBlank()) {
            return ProductStatus.UP;
        }
        Set<String> words = Set.copyOf(Arrays.asList(state.toUpperCase(Locale.ROOT).split("[^A-Z]+")));
        if (words.stream().anyMatch(DOWN::contains)) {
            return ProductStatus.DOWN;
        }
        if (words.stream().anyMatch(WARNING::contains)) {
            return ProductStatus.WARNING;
        }
        return ProductStatus.UP;
    }

    private StateWords() {
    }
}
