package com.leonycosta.ward.alert;

public enum AlertType {
    // the component failed twice in a row
    DOWN,
    // the component answered again after an alerted outage
    RECOVERED,
    // the "Send test" button on the notifications screen
    TEST
}
