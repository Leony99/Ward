package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.ProductStatus;

import java.time.Duration;
import java.util.Optional;

// The result of one run of a product: the new state, the status to record in the database (only on changes, or the
// product's first status), what changed and, when it came back, how long it was down.
public record Outcome(ProductState next, Optional<ProductStatus> record, Change change, Duration downFor) {
}
