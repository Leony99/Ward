package com.leonycosta.ward.provider.google;

// Where Ward talks to Google. In production these are Google's real addresses (application.properties); the tests point
// them to a fake Google. tokenUri is also the ONLY token address a key may name: a key that names another one is
// refused before any call, so a forged key cannot make Ward call an address of its choosing.
// statusPage is public (no token): layer 1 of the check. Layer 2 needs only the inventory (asset) and billing.
public record GoogleEndpoints(String tokenUri, String resourceManager, String asset, String billing, String statusPage) {
}
