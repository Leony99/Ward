package com.leonycosta.ward.check;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.OptionalInt;

// POST /internal/check: a tick. Cloud Scheduler calls it every 5 minutes. Answers {"ran": true, "projects": n} (how
// many projects ran) or {"ran": false} (a tick was already running). It is a robot call, without a session or CSRF:
// who may call it is SchedulerAuth's (in production a Google ID token for the scheduler's account; else the key).
@RestController
public class CheckController {

    private final CheckService service;
    private final SchedulerAuth auth;

    public CheckController(CheckService service, SchedulerAuth auth) {
        this.service = service;
        this.auth = auth;
    }

    @PostMapping("/internal/check")
    public ResponseEntity<Map<String, Object>> check(
            @RequestHeader(name = "X-Ward-Key", required = false) String key,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!auth.allowed(key, authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        OptionalInt projects = service.tick();
        // empty = a tick was already running, and this request was ignored
        return ResponseEntity.ok(projects.isPresent()
                ? Map.of("ran", true, "projects", projects.getAsInt())
                : Map.of("ran", false));
    }
}
