package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;

// 404: does not exist, or belongs to another user (both answer the same, so nothing reveals what exists).
public class NotFoundException extends LocalizedException {

    private static final long serialVersionUID = 1L;

    public NotFoundException(String code, Object... args) {
        super(HttpStatus.NOT_FOUND, null, code, args);
    }
}
