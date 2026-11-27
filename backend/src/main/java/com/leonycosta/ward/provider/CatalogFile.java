package com.leonycosta.ward.provider;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

// Reads a provider's catalog, a data file in src/main/resources/catalog/ (google-cloud.json, cloudflare.json): the
// products Ward knows, their names on the status page and what layer 2 checks. A new product is a new entry in the file,
// not new code. A broken file stops Ward at start-up (the class that loads it fails), never silently.
public final class CatalogFile {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static JsonNode read(String name) {
        try (InputStream in = CatalogFile.class.getResourceAsStream("/catalog/" + name)) {
            if (in == null) {
                throw new IllegalStateException("catalog/" + name + " is missing");
            }
            return JSON.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException("catalog/" + name + " cannot be read", e);
        }
    }

    // a field's text; null when absent
    public static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    // a list of texts; empty when absent
    public static List<String> texts(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || !value.isArray() ? List.of() : value.valueStream().map(JsonNode::asString).toList();
    }

    // a list of checks ({status, code}); empty when absent
    public static List<Catalog.Check> checks(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || !value.isArray() ? List.of() : value.valueStream()
                .map(c -> new Catalog.Check(ProductStatus.valueOf(c.get("status").asString()), c.get("code").asString()))
                .toList();
    }

    private CatalogFile() {
    }
}
