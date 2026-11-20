package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

// Ward's screens (the frontend build) live in static/ inside the jar, and Spring serves those files by itself
// (/ → index.html, /assets/... → the .js and .css). But React routes such as /sign-in are not files: on a refresh,
// Spring would answer 404. Here they get index.html, and React decides which screen to show.
//
// Only single-level paths without a dot (a dot = a file, like /favicon.svg). Spring's own paths
// (api, oauth2, login, internal, actuator, error) never become a screen.
@Controller
public class SpaController {

    private static final Set<String> SPRING_PATHS = Set.of("api", "oauth2", "login", "internal", "actuator", "error");

    @GetMapping("/{path:[^.]+}")
    public String screen(@PathVariable String path) {
        if (SPRING_PATHS.contains(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "forward:/index.html";
    }
}
