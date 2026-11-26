package com.leonycosta.ward.provider;

import java.util.List;

// A short explanation that the screens and the reports translate: a key from messages.properties (and the
// screen's JSON) plus its arguments, e.g. ("detail.http-status", ["503"]).
public record Detail(String code, List<String> args) {

    public Detail {
        args = List.copyOf(args);
    }

    public static Detail of(String code, String... args) {
        return new Detail(code, List.of(args));
    }
}
