package com.leonycosta.ward.provider;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

// Test helpers for the providers' catalog files: the official names of the status pages (a copy, in
// src/test/resources/catalog) and the screen's texts (frontend/src/i18n), to check a catalog against both.
public final class CatalogFiles {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    // the lines of a copy of a status page's names (one per line)
    public static Set<String> officialNames(String file) {
        try (InputStream in = CatalogFiles.class.getResourceAsStream("/catalog/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(l -> !l.isEmpty()).collect(Collectors.toSet());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // the screen's text for a message key ("catalog.exists") in a language ("en", "pt-BR"); null when missing
    public static String screenText(String language, String key) {
        try {
            JsonNode node = JSON.readTree(Files.readString(Path.of("../frontend/src/i18n/" + language + ".json")));
            for (String part : key.split("\\.")) {
                node = node == null ? null : node.get(part);
            }
            return node == null || !node.isString() ? null : node.asString();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // every check code of a catalog (on every product, and per product)
    public static List<String> codes(Catalog catalog) {
        return java.util.stream.Stream.concat(catalog.everyProduct().stream(),
                        catalog.products().stream().flatMap(p -> p.checks().stream()))
                .map(Catalog.Check::code).distinct().toList();
    }

    private CatalogFiles() {
    }
}
