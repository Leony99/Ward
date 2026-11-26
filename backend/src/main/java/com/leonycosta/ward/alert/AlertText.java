package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.provider.Detail;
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
// Lines: the providers that could not be read, then the products that changed, then the down ones, then the
// rest (box and row order inside each group).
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
        for (UnreachableLine u : report.unreachable()) {
            text.add(u.change() == Change.CAME_BACK
                    ? text(locale, "report.line.reachable", u.provider())
                    : text(locale, "report.line.unreachable", u.provider(), detail(u.error(), locale)));
        }
        for (ReportLine line : lines) {
            text.add(line(line, report.zone(), locale));
        }
        text.add(text(locale, "alert.line.dashboard", dashboardUrl));

        boolean anyDown = lines.stream().anyMatch(l -> l.status().down())
                || report.unreachable().stream().anyMatch(u -> u.change() != Change.CAME_BACK);
        boolean anyWarning = lines.stream().anyMatch(l -> l.status().warning());
        Notice.Tone tone = anyDown ? Notice.Tone.BAD : anyWarning ? Notice.Tone.WARN : Notice.Tone.GOOD;
        return new Notice(title(report, lines, locale), text, tone);
    }

    public Notice test(String project, Locale locale, String dashboardUrl) {
        Locale l = locale(locale);
        return new Notice(text(l, "alert.title.test", project),
                List.of(text(l, "alert.line.test"), text(l, "alert.line.dashboard", dashboardUrl)), Notice.Tone.INFO);
    }

    private String title(Report report, List<ReportLine> lines, Locale locale) {
        List<ReportLine> changed = lines.stream().filter(l -> l.change() != Change.NONE).toList();
        List<UnreachableLine> boxes = report.unreachable().stream().filter(u -> u.change() != Change.NONE).toList();
        long down = lines.stream().filter(l -> l.status().down()).count()
                + report.unreachable().stream().filter(u -> u.change() != Change.CAME_BACK).count();
        long warnings = lines.stream().filter(l -> l.status().warning()).count();
        String head;
        // the title only states the status ("Google Cloud Run is down"), never "went down" / "came back"
        if (boxes.size() == 1 && changed.isEmpty()) {
            UnreachableLine only = boxes.getFirst();
            String code = only.change() == Change.CAME_BACK ? "report.title.provider-back" : "report.title.provider-unreachable";
            head = text(locale, code, report.project(), only.provider());
        } else if (changed.size() == 1 && boxes.isEmpty()) {
            ReportLine only = changed.getFirst();
            String code = switch (only.change()) {
                case WARNED -> "report.title.component-warning";
                case CLEARED -> "report.title.component-cleared";
                default -> only.status().down() ? "report.title.component-down" : "report.title.component-up";
            };
            head = text(locale, code, report.project(), only.product());
        } else if (down == 0 && warnings > 0) {
            head = text(locale, "report.title.warnings", report.project(), warnings);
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
        return line.status().down() ? 1 : line.status().warning() ? 2 : 3;
    }

    // "✕ Google Cloud Run · Google Cloud · HTTP 503 · down since Nov 21, 05:00"
    private String line(ReportLine line, ZoneId zone, Locale locale) {
        String code = switch (line.status()) {
            case DOWN -> "report.line.down";
            case WARNING -> "report.line.warning";
            case UP -> "report.line.up";
        };
        String text = text(locale, code, line.product(), line.provider());
        if (line.detail() != null) {
            text += " · " + detail(line.detail(), locale);
        }
        if (line.status().down() && line.downSince() != null) {
            text += " " + text(locale, "report.line.down-since", time(line.downSince(), zone, locale));
        }
        if (line.change() == Change.CAME_BACK && line.downFor() != null) {
            text += " " + text(locale, "report.line.down-for", duration(line.downFor()));
        }
        return text;
    }

    // A provider's detail is a message key with arguments; an unknown key goes out as the key itself
    private String detail(Detail detail, Locale locale) {
        if (detail == null) {
            return "";
        }
        return messages.getMessage(detail.code(), detail.args().toArray(), detail.code(), locale);
    }

    // "7 min", "2 h 15 min" (the same in both languages)
    static String duration(Duration d) {
        long minutes = Math.max(1, d.toMinutes());
        return minutes < 60 ? minutes + " min" : (minutes / 60) + " h " + (minutes % 60) + " min";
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
