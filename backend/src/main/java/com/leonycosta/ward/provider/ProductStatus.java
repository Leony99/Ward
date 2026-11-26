package com.leonycosta.ward.provider;

// A product's status, as its provider reports it.
//   UP        working
//   DOWN      not working: the only status that is an outage (reported when it starts and when it ends)
//   SLEEPING  stopped on purpose, wakes on demand (e.g. a Neon database): grey, never reported
//   PRESENT   exists; Ward does not read a status for this kind of product: grey, never reported
public enum ProductStatus {
    UP,
    DOWN,
    SLEEPING,
    PRESENT;

    public boolean down() {
        return this == DOWN;
    }
}
