package com.leonycosta.ward.alert;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

// What an alert tells. component, url, httpStatus, error and downFor may be null (e.g. in the test alert).
// locale: the language of the project owner, in which the alert is written.
public record AlertMessage(AlertType type, String project, String component, String url, Integer httpStatus,
                           String error, Instant at, Duration downFor, Locale locale) {
}
