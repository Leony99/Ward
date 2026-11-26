package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.ProductStatus;

import java.time.Duration;
import java.time.Instant;

// One product in a report: how the run went for it. product and provider are names ("Google Cloud Run",
// "Google Cloud"); detail is translated by AlertText. downSince only when DOWN; downFor only when it CAME_BACK.
public record ReportLine(String product, String provider, ProductStatus status, Detail detail, Instant downSince,
                         Change change, Duration downFor) {
}
