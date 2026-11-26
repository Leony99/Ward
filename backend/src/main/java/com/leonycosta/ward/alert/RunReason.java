package com.leonycosta.ward.alert;

// Why a project ran: on a tick, or by hand.
public enum RunReason {
    // one of its slots fell between the previous tick and now
    SCHEDULED,
    // it was just created or edited
    SAVED,
    // Ward just started and the project has not run since
    WARMUP,
    // its owner clicked "check now" on the card
    MANUAL
}
