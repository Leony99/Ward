package com.leonycosta.ward.check;

// A component's status on the dashboard. Only UP and DOWN go to the database (status_event); the others only exist
// on screen.
public enum ComponentStatus {
    // answered 2xx or 3xx
    UP,
    // failed twice in a row
    DOWN,
    // component without a url (e.g. the database, until the Neon integration in phase 2)
    UNMONITORED,
    // has a url, but there has been no check since Ward started
    CHECKING
}
