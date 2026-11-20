package com.leonycosta.ward.config;

import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Locale;
import java.util.stream.Collectors;

// Turns errors into ProblemDetail responses (the standard JSON error format: status, title, detail).
// The screen shows the "detail" to the user, in the language it asked for (Accept-Language, see Languages).
@RestControllerAdvice
public class ErrorHandler extends ResponseEntityExceptionHandler {

    private final MessageSource messages;

    public ErrorHandler(MessageSource messages) {
        this.messages = messages;
    }

    // Not found (404), rule broken (400), alert channel refused (502)...: the key becomes the text
    @ExceptionHandler(LocalizedException.class)
    ProblemDetail localized(LocalizedException e, Locale locale) {
        return ProblemDetail.forStatusAndDetail(e.status(), messages.getMessage(e.code(), e.args(), e.code(), locale));
    }

    // Invalid fields (@NotBlank, @Size...): joins the messages into a single text. Bean Validation already wrote
    // them in the request language ({validation...} keys come from the same messages files).
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail));
    }
}
