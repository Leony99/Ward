package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

// The rule that decides, on every run, a product's status, what changed and whether to record an event.
// Every change of status (UP, WARNING, DOWN) is recorded; only DOWN counts as downtime.
//
//   the retry's answer wins when there was one (a blip that recovered is not reported)
//   DOWN after anything else recorded, or first record DOWN   → WENT_DOWN, records DOWN
//   not DOWN after a recorded DOWN                            → CAME_BACK, records the status (with the downtime)
//   not DOWN with no event yet                                → records the status, no change (not news)
//   WARNING after a recorded UP                               → WARNED, records WARNING
//   UP after a recorded WARNING                               → CLEARED, records UP
//   the same status as the last record                        → nothing
//
// It has no state of its own and does not touch the database: it receives the current state and returns the next one.
@Component
public class StatusRule {

    // retry: null when there was no second attempt; at: when the product was checked
    public Outcome decide(ProductState current, ProductReport first, ProductReport retry, Instant at) {
        ProductReport last = retry == null ? first : retry;
        ProductStatus recorded = current.lastRecorded();
        if (last.status().down()) {
            if (recorded == ProductStatus.DOWN) {
                Instant since = current.downSince() == null ? at : current.downSince();
                return new Outcome(new ProductState(ProductStatus.DOWN, last.detail(), at, since, ProductStatus.DOWN),
                        Optional.empty(), Change.NONE, null);
            }
            return new Outcome(new ProductState(ProductStatus.DOWN, last.detail(), at, at, ProductStatus.DOWN),
                    Optional.of(ProductStatus.DOWN), Change.WENT_DOWN, null);
        }
        ProductStatus status = last.status();
        if (recorded == ProductStatus.DOWN) {
            Duration downFor = current.downSince() == null ? null : Duration.between(current.downSince(), at);
            return new Outcome(next(last, at, status), Optional.of(status), Change.CAME_BACK, downFor);
        }
        if (recorded == null) {
            return new Outcome(next(last, at, status), Optional.of(status), Change.NONE, null);
        }
        if (recorded != status) {
            Change change = status.warning() ? Change.WARNED : Change.CLEARED;
            return new Outcome(next(last, at, status), Optional.of(status), change, null);
        }
        return new Outcome(next(last, at, recorded), Optional.empty(), Change.NONE, null);
    }

    private static ProductState next(ProductReport last, Instant at, ProductStatus recorded) {
        return new ProductState(last.status(), last.detail(), at, null, recorded);
    }
}
