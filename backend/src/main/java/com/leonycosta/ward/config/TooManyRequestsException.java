package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;

// 429: the person made too many calls of this kind in a short time (RateLimiter). Trying again after the seconds it
// names works.
public class TooManyRequestsException extends LocalizedException {

    private static final long serialVersionUID = 1L;

    public TooManyRequestsException(long seconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, null, "error.too-many", seconds);
    }
}
