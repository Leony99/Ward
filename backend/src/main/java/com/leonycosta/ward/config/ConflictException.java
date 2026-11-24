package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;

// 409: the request is fine, but something else is in the way right now (e.g. a check that is still running).
// Trying again a little later works.
public class ConflictException extends LocalizedException {

    private static final long serialVersionUID = 1L;

    public ConflictException(String code, Object... args) {
        super(HttpStatus.CONFLICT, null, code, args);
    }
}
