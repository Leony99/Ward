package com.leonycosta.ward.check;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.OptionalInt;

// POST /internal/check: a tick. Cloud Scheduler calls it every 5 minutes, with WARD_INTERNAL_KEY in the X-Ward-Key
// header. Answers {"ran": true, "projects": n} (how many projects ran) or {"ran": false} (a tick was already running).
// It is a robot call, without a session or CSRF: the key is the only protection.
//
// The comparison uses MessageDigest.isEqual, which takes the same time whether it matches or not: a plain equals()
// stops at the first different character, and measuring that time would help guess the key bit by bit.
@RestController
public class CheckController {

    private final CheckService service;
    private final byte[] key;

    public CheckController(CheckService service, @Value("${ward.internal-key}") String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("Set WARD_INTERNAL_KEY");
        }
        this.service = service;
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/internal/check")
    public ResponseEntity<Map<String, Object>> check(
            @RequestHeader(name = "X-Ward-Key", required = false) String received) {
        if (received == null || !MessageDigest.isEqual(key, received.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        OptionalInt projects = service.tick();
        // empty = a tick was already running, and this request was ignored
        return ResponseEntity.ok(projects.isPresent()
                ? Map.of("ran", true, "projects", projects.getAsInt())
                : Map.of("ran", false));
    }
}
