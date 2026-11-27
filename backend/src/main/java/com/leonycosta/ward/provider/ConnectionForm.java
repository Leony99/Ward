package com.leonycosta.ward.provider;

// How Ward connects to a provider (Leony, 2026-11-27):
//   STATUS_PAGE    no key: only the provider's public status page (layer 1)
//   READ_ONLY_KEY  a key that can only read the provider's API (Google Cloud, Cloudflare): layers 1 and 2
//   DIRECT         a connection to the resource itself with a user that can only read (Neon's database): layers 1 and 2
public enum ConnectionForm {
    STATUS_PAGE,
    READ_ONLY_KEY,
    DIRECT
}
