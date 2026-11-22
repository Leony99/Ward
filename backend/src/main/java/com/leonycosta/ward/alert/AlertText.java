package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.check.ComponentStatus;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

// The text of what goes out, the same on every channel, in the owner's language
// (report.* and alert.* keys in messages.properties and messages_pt_BR.properties).
//
//   Pack — API is down · check of 06:00
//   ✕ API · https://… · HTTP 503 · down since Nov 21, 05:00
//   ✓ Site · 200 · 180 ms
//   Dashboard: https://…
//
// Lines: the components that changed, then the down ones, then the up ones (box order inside each group).
@Component
public class AlertText {

    private final MessageSource messages;

    public AlertText(MessageSource messages) {
        this.messages = messages;
    }

    public Notice report(Report report, String dashboardUrl) {
        Locale locale = locale(report.locale());
        List<ReportLine> lines = new ArrayList<>(report.lines());
        // stable sort: inside each group the box order stays
        lines.sort(Comparator.comparingInt(AlertText::group));

        List<String> text = new ArrayList<>();
        for (ReportLine line : lines) {
            text.add(line.status() == ComponentStatus.DOWN ? downLine(line, report.zone(), locale) : upLine(line, locale));
        }
        text.add(text(locale, "alert.line.dashboard", dashboardUrl));

        boolean anyDown = lines.stream().anyMatch(l -> l.status() == ComponentStatus.DOWN);
        return new Notice(title(report, lines, locale), text, anyDown ? Notice.Tone.BAD : Notice.Tone.GOOD);
    }

    public Notice test(String project, Locale locale, String dashboardUrl) {
        Locale l = locale(locale);
        return new Notice(text(l, "alert.title.test", project),
                List.of(text(l, "alert.line.test"), text(l, "alert.line.dashboard", dashboardUrl)), Notice.Tone.INFO);
    }

    private String title(Report report, List<ReportLine> lines, Locale locale) {
        List<ReportLine> changed = lines.stream().filter(l -> l.change() != Change.NONE).toList();
        long down = lines.stream().filter(l -> l.status() == ComponentStatus.DOWN).count();
        String head;
        // the title only states the status ("API is down"), never "went down" / "came back"
        if (changed.size() == 1) {
            ReportLine only = changed.getFirst();
            String code = only.status() == ComponentStatus.DOWN ? "report.title.component-down" : "report.title.component-up";
            head = text(locale, code, report.project(), only.component());
        } else if (down == 0) {
            head = text(locale, "report.title.all-up", report.project());
        } else {
            head = text(locale, "report.title.down", report.project(), down);
        }
        String slot = DateTimeFormatter.ofPattern("HH:mm").withZone(report.zone()).format(report.slot());
        return head + " " + text(locale, "report.title.suffix", slot);
    }

    private static int group(ReportLine line) {
        if (line.change() != Change.NONE) {
            return 0;
        }
        return line.status() == ComponentStatus.DOWN ? 1 : 2;
    }

    private String downLine(ReportLine line, ZoneId zone, Locale locale) {
        String reason = line.httpStatus() != null ? "HTTP " + line.httpStatus() : reason(line.error(), locale);
        String text = text(locale, "report.line.down", line.component(), line.url(), reason);
        if (line.downSince() != null) {
            text += " " + text(locale, "report.line.down-since", time(line.downSince(), zone, locale));
        }
        return text;
    }

    private String upLine(ReportLine line, Locale locale) {
        String text = text(locale, "report.line.up", line.component(), String.valueOf(line.httpStatus()),
                String.valueOf(line.latencyMs()));
        if (line.change() == Change.CAME_BACK && line.downFor() != null) {
            text += " " + text(locale, "report.line.down-for", duration(line.downFor()));
        }
        return text;
    }

    // "7 min", "2 h 15 min" (the same in both languages)
    static String duration(Duration d) {
        long minutes = Math.max(1, d.toMinutes());
        return minutes < 60 ? minutes + " min" : (minutes / 60) + " h " + (minutes % 60) + " min";
    }

    // The checker writes short English reasons ("timed out", "host not found"...): check.error.timed-out and so on
    // translate them. An unknown reason (e.g. a raw network error) goes out as it is.
    private String reason(String error, Locale locale) {
        if (error == null) {
            return "";
        }
        return messages.getMessage("check.error." + error.replace(' ', '-'), null, error, locale);
    }

    private String time(Instant at, ZoneId zone, Locale locale) {
        return DateTimeFormatter.ofPattern(text(locale, "alert.time-pattern"), locale).withZone(zone).format(at);
    }

    private String text(Locale locale, String code, Object... args) {
        return messages.getMessage(code, args, locale);
    }

    private static Locale locale(Locale locale) {
        return locale != null ? locale : Locale.ENGLISH;
    }
}
