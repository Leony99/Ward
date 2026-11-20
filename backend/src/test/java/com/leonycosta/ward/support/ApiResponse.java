package com.leonycosta.ward.support;

import com.jayway.jsonpath.JsonPath;

import java.util.List;

// The response of an API call in the tests: the HTTP status and the JSON body.
// Fields are read with JsonPath: "$.name" is the name field, "$.items[0].id" the first item's id,
// "$.length()" the size of a list.
public record ApiResponse(int status, String body) {

    // Checks the status and returns the response itself, for chaining: post(...).expect(201).str("$.id")
    public ApiResponse expect(int expected) {
        if (status != expected) {
            throw new AssertionError("Expected status " + expected + ", got " + status + ". Body: " + body);
        }
        return this;
    }

    public <T> T read(String path) {
        return JsonPath.read(body, path);
    }

    public String str(String path) {
        Object value = read(path);
        return value == null ? null : value.toString();
    }

    public int integer(String path) {
        return ((Number) read(path)).intValue();
    }

    public List<String> list(String path) {
        List<Object> values = read(path);
        return values.stream().map(String::valueOf).toList();
    }

    public int size() {
        return read("$.length()");
    }

    // size of a list inside the response, like size("$.items")
    public int size(String listPath) {
        return read(listPath + ".length()");
    }
}
