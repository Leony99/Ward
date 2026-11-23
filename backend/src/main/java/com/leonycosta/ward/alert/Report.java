package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

// The report of one project's run: one line per component with a url, in the order of the boxes.
// slot: the time of the run (shown in the title, in the project's zone); locale: the owner's language.
public record Report(String project, Instant slot, ZoneId zone, Locale locale, List<ReportLine> lines) {

    public Report {
        lines = List.copyOf(lines);
    }

    // A component went down or came back in this run
    public boolean changed() {
        return lines.stream().anyMatch(l -> l.change() != Change.NONE);
    }
}
