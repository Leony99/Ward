package com.leonycosta.ward.alert;

import java.util.List;

// A message ready to go out through any channel: the title, the lines and the tone (Discord's embed color).
public record Notice(String title, List<String> lines, Tone tone) {

    public enum Tone {
        // something is down
        BAD,
        // everything is up
        GOOD,
        // nothing is down, but something has a warning
        WARN,
        // the channel test
        INFO
    }
}
