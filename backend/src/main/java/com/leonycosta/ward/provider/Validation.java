package com.leonycosta.ward.provider;

import java.util.List;

// What a provider says about a key: the account it belongs to (shown on screen, e.g. "pack-prod · ward-reader@…")
// and the problems that stop it from being used (empty = valid). Each problem is a message key with arguments.
public record Validation(String account, List<Detail> problems) {

    public Validation {
        problems = List.copyOf(problems);
    }

    public static Validation ok(String account) {
        return new Validation(account, List.of());
    }

    public static Validation problem(Detail problem) {
        return new Validation(null, List.of(problem));
    }

    public boolean valid() {
        return problems.isEmpty();
    }
}
