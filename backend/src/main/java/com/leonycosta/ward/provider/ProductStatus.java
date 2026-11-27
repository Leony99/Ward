package com.leonycosta.ward.provider;

// A product's status, the same rule for every provider:
//   UP       green: everything is fine
//   WARNING  yellow: there is a warning, but it still works
//   DOWN     red: anything that keeps the project from working normally (the only status that is an outage)
// Errors in the monitored application's own code never count.
public enum ProductStatus {
    UP,
    WARNING,
    DOWN;

    public boolean down() {
        return this == DOWN;
    }

    public boolean warning() {
        return this == WARNING;
    }
}
