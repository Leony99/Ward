package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

// The report of one project's run: one line per product, in the order of the boxes and their rows.
// slot: the time of the run (shown in the title, in the project's zone); locale: the owner's language.
// unreachable: the providers that could not be read (or can be read again), shown before the products.
public record Report(String project, Instant slot, ZoneId zone, Locale locale, List<ReportLine> lines,
                     List<UnreachableLine> unreachable) {

    public Report {
        lines = List.copyOf(lines);
        unreachable = List.copyOf(unreachable);
    }

    public Report(String project, Instant slot, ZoneId zone, Locale locale, List<ReportLine> lines) {
        this(project, slot, zone, locale, lines, List.of());
    }

    // A product went down or came back in this run
    public boolean changed() {
        return lines.stream().anyMatch(l -> l.change() != Change.NONE)
                || unreachable.stream().anyMatch(u -> u.change() != Change.NONE);
    }
}
