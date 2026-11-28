package com.leonycosta.ward.provider;

import java.util.List;
import java.util.Map;

// What a provider says about a key: the account it belongs to (shown on screen, e.g. "shop-prod · ward-reader@…"),
// the problems that stop it from being used (empty = valid), each a message key with arguments, and — for a provider
// whose key reaches more than one project (Provider.choosesResources, e.g. a Cloudflare account) — the account's
// resources by product key ({"workers": ["shop-loja", "blog"]}), so the person ticks the ones the project uses.
public record Validation(String account, List<Detail> problems, Map<String, List<String>> resources) {

    public Validation {
        problems = List.copyOf(problems);
        resources = resources == null ? Map.of() : Map.copyOf(resources);
    }

    public Validation(String account, List<Detail> problems) {
        this(account, problems, Map.of());
    }

    public static Validation ok(String account) {
        return new Validation(account, List.of());
    }

    public static Validation problem(Detail problem) {
        return new Validation(null, List.of(problem));
    }

    public Validation withResources(Map<String, List<String>> resources) {
        return new Validation(account, problems, resources);
    }

    public boolean valid() {
        return problems.isEmpty();
    }
}
