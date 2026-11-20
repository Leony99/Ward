package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;

import java.util.Arrays;

// An error whose text is shown to the user in their language. It carries a message key (from messages.properties)
// and its arguments, not the final text: ErrorHandler resolves it with the language of the request.
public abstract class LocalizedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final HttpStatus status;
    private final String code;
    private final transient Object[] args;

    protected LocalizedException(HttpStatus status, Throwable cause, String code, Object... args) {
        super(code, cause);
        this.status = status;
        this.code = code;
        this.args = args;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Object[] args() {
        return args.clone();
    }

    // for the logs: the key and its arguments, e.g. "error.delivery.discord-refused [404]"
    @Override
    public String getMessage() {
        return args.length == 0 ? code : code + " " + Arrays.toString(args);
    }
}
