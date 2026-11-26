package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;

// 400: the request is well formed, but breaks one of Ward's rules (e.g. an unknown provider, blocked address).
// The message is shown on screen, so it must be understandable.
public class RuleViolationException extends LocalizedException {

    private static final long serialVersionUID = 1L;

    public RuleViolationException(String code, Object... args) {
        super(HttpStatus.BAD_REQUEST, null, code, args);
    }
}
