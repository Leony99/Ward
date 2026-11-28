package com.leonycosta.ward.provider.google;

import com.leonycosta.ward.provider.Detail;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

// A Google Cloud service account key (the JSON file the person downloads), read and checked:
//   - not the key's id from the console's list (said apart, as people paste it);
//   - at most 10 KB, type "service_account", with project_id, client_email and private_key;
//   - token_uri exactly the allowed one (Google's), so a forged key cannot send Ward elsewhere.
// toString never shows the private key.
record GoogleKey(String projectId, String clientEmail, PrivateKey privateKey, String tokenUri) {

    private static final java.util.regex.Pattern PROJECT_ID =
            java.util.regex.Pattern.compile("(?:[a-z][a-z0-9.-]{0,62}:)?[a-z][a-z0-9-]{4,28}[a-z0-9]");

    static final int MAX_SIZE = 10_000;
    // the key's id the console lists (40 hex characters), often pasted instead of the downloaded file
    private static final java.util.regex.Pattern KEY_ID = java.util.regex.Pattern.compile("[0-9a-f]{40}");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    // A key that cannot be used, with the reason as a message key
    static final class Problem extends RuntimeException {

        final transient Detail detail;

        Problem(Detail detail) {
            super(detail.code());
            this.detail = detail;
        }
    }

    static GoogleKey parse(String text, String allowedTokenUri) {
        if (text == null || text.isBlank() || text.length() > MAX_SIZE) {
            throw new Problem(Detail.of("key.invalid"));
        }
        if (KEY_ID.matcher(text.strip()).matches()) {
            throw new Problem(Detail.of("key.key-id"));
        }
        JsonNode json;
        try {
            json = JSON.readTree(text);
        } catch (RuntimeException e) {
            throw new Problem(Detail.of("key.invalid"));
        }
        if (json == null || !json.isObject() || !"service_account".equals(field(json, "type"))) {
            throw new Problem(Detail.of("key.invalid"));
        }
        String projectId = field(json, "project_id");
        String email = field(json, "client_email");
        String pem = field(json, "private_key");
        if (projectId == null || email == null || pem == null) {
            throw new Problem(Detail.of("key.invalid"));
        }
        // Google's own format ("my-project-123", or "example.com:my-project" for older ones): the id goes into the
        // paths of Google's APIs, so nothing else may come in through it
        if (!PROJECT_ID.matcher(projectId).matches()) {
            throw new Problem(Detail.of("key.invalid"));
        }
        String tokenUri = field(json, "token_uri");
        if (!allowedTokenUri.equals(tokenUri)) {
            throw new Problem(Detail.of("key.token-uri"));
        }
        return new GoogleKey(projectId, email, privateKey(pem), tokenUri);
    }

    String account() {
        return projectId + " · " + clientEmail;
    }

    private static String field(JsonNode json, String name) {
        JsonNode node = json.get(name);
        return node == null || !node.isString() || node.asString().isBlank() ? null : node.asString();
    }

    // "-----BEGIN PRIVATE KEY----- …" (PKCS#8, as Google writes it) → an RSA private key
    private static PrivateKey privateKey(String pem) {
        try {
            String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s", "");
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (Exception e) {
            throw new Problem(Detail.of("key.invalid"));
        }
    }

    @Override
    public String toString() {
        return "GoogleKey[" + account() + "]";
    }
}
