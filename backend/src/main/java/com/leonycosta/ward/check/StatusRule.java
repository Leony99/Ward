package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

// The rule that decides, on every run, a product's status, what changed and whether to record an event.
// Only "down" or "not down" matters for a change: UP, SLEEPING and PRESENT are all "not down".
//
//   the retry's answer wins when there was one (a blip that recovered is not reported)
//   down after a recorded "not down", or first record down   → WENT_DOWN, records DOWN
//   not down after a recorded DOWN                           → CAME_BACK, records the status (with the downtime)
//   not down with no event yet                               → records the status, no change (not news)
//   the same "down or not" as the last record                → nothing
//
// It has no state of its own and does not touch the database: it receives the current state and returns the next one.
@Component
public class StatusRule {

    // retry: null when there was no second attempt; at: when the product was checked
    public Outcome decide(ProductState current, ProductReport first, ProductReport retry, Instant at) {
        ProductReport last = retry == null ? first : retry;
        boolean wasDown = Boolean.TRUE.equals(current.lastRecordedDown());
        if (last.status().down()) {
            if (wasDown) {
                Instant since = current.downSince() == null ? at : current.downSince();
                return new Outcome(new ProductState(ProductStatus.DOWN, last.detail(), at, since, true),
                        Optional.empty(), Change.NONE, null);
            }
            return new Outcome(new ProductState(ProductStatus.DOWN, last.detail(), at, at, true),
                    Optional.of(ProductStatus.DOWN), Change.WENT_DOWN, null);
        }
        ProductState next = new ProductState(last.status(), last.detail(), at, null, false);
        if (wasDown) {
            Duration downFor = current.downSince() == null ? null : Duration.between(current.downSince(), at);
            return new Outcome(next, Optional.of(last.status()), Change.CAME_BACK, downFor);
        }
        Optional<ProductStatus> record = current.lastRecordedDown() == null
                ? Optional.of(last.status())
                : Optional.empty();
        return new Outcome(next, record, Change.NONE, null);
    }
}
