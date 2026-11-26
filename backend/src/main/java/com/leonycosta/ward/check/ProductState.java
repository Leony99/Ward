package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.ProductStatus;

import java.time.Instant;

// The current state of a product, kept in memory (CurrentState) between one run and the next.
//
//   status, detail, checkedAt: what the dashboard shows (status null = not checked yet since Ward started)
//   downSince:        when the outage started; used to tell how long it was down
//   lastRecordedDown: whether the last event written to the database was an outage; null = no event yet
public record ProductState(ProductStatus status, Detail detail, Instant checkedAt, Instant downSince,
                           Boolean lastRecordedDown) {

    // Before the first run since Ward started. Both values come from the last recorded event: if it was an
    // outage, its report already went out and must not go out again.
    public static ProductState initial(Boolean lastRecordedDown, Instant downSince) {
        return new ProductState(null, null, null, downSince, lastRecordedDown);
    }
}
