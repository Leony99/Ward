package com.leonycosta.ward.check;

// Checks whether a component is up. Today there is only the HTTP check (HttpChecker); phase 2 adds the provider
// integrations (Neon, Cloud Run, Cloudflare...), each as a new implementation.
// Never throws: any problem becomes a "down" result with the reason in error.
public interface Checker {

    CheckResult check(String url);
}
