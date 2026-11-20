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

// POST /internal/check: Cloud Scheduler calls it every minute, with WARD_INTERNAL_KEY in the X-Ward-Key header.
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
    public ResponseEntity<Map<String, Boolean>> check(
            @RequestHeader(name = "X-Ward-Key", required = false) String received) {
        if (received == null || !MessageDigest.isEqual(key, received.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        // false = a cycle was already running, and this request was ignored
        return ResponseEntity.ok(Map.of("ran", service.checkAll()));
    }
}
