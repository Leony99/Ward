package com.leonycosta.ward.provider.cloudflare;

// Cloudflare's addresses: its API (with the token) and its public status page (no token). The tests point both to a
// fake server.
record CloudflareEndpoints(String api, String statusPage) {
}
