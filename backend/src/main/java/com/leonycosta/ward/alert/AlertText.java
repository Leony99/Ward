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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// The text of what goes out, the same on every channel, in the owner's language
// (report.* and alert.* keys in messages.properties and messages_pt_BR.properties).
//
//   Shop — 1 warning · check of 06:00
//
//   ⚠ Cloudflare
//       Cloudflare Workers · notice from the provider: Workers: degraded performance
//   ✓ Google Cloud
//
//   Dashboard: https://…
//
// Like the dashboard: one line per provider (first those that could not be read or can be read again, then the others
// in box order), with the icon of its worst status (✕ something down or the
// provider could not be read, ⚠ a warning, ✓ all up); under it, indented, each product with news or a problem (it
// changed, it is down, it has a warning: the changed ones first, then down, then warnings) and why the provider could
// not be read, or that it can be read again. The title only states a status when something is down or has a warning;
// otherwise it is the project and the time ("Shop · check of 06:00").
@Component
public class AlertText {

    // The indent of a product's line: no-break spaces, because Discord trims the ordinary spaces at a line's start
    public static final String INDENT = "\u00A0\u00A0\u00A0\u00A0";

    private final MessageSource messages;

    public AlertText(MessageSource messages) {
        this.messages = messages;
    }

    public Notice report(Report report, String dashboardUrl) {
        Locale locale = locale(report.locale());
        List<ReportLine> lines = report.lines();
        Map<String, UnreachableLine> unreachable = new LinkedHashMap<>();
        report.unreachable().forEach(u -> unreachable.put(u.provider(), u));

        // first the providers that could not be read (or can be read again), then the others in box order
        Set<String> providers = new LinkedHashSet<>(unreachable.keySet());
        lines.forEach(l -> providers.add(l.provider()));

        List<String> text = new ArrayList<>();
        for (String provider : providers) {
            UnreachableLine u = unreachable.get(provider);
            boolean unreadable = u != null && u.change() != Change.CAME_BACK;
            // stable sort: inside each group the row order stays
            List<ReportLine> news = lines.stream().filter(l -> l.provider().equals(provider) && news(l))
                    .sorted(Comparator.comparingInt(AlertText::group)).toList();
            String icon = unreadable || news.stream().anyMatch(l -> l.status().down()) ? "report.line.provider-down"
                    : news.stream().anyMatch(l -> l.status().warning()) ? "report.line.provider-warning"
                    : "report.line.provider-up";
            text.add(text(locale, icon, provider));
            if (u != null) {
                text.add(INDENT + (unreadable ? detail(u.error(), locale) : text(locale, "report.line.reachable")));
            }
            for (ReportLine line : news) {
                text.add(INDENT + line(line, report.zone(), locale));
            }
        }
        // a blank line sets the dashboard link apart
        text.add("");
        text.add(text(locale, "alert.line.dashboard", dashboardUrl));

        boolean anyDown = lines.stream().anyMatch(l -> l.status().down())
                || report.unreachable().stream().anyMatch(x -> x.change() != Change.CAME_BACK);
        boolean anyWarning = lines.stream().anyMatch(l -> l.status().warning());
        Notice.Tone tone = anyDown ? Notice.Tone.BAD : anyWarning ? Notice.Tone.WARN : Notice.Tone.GOOD;
        return new Notice(title(report, locale), text, tone);
    }

    public Notice test(String project, Locale locale, String dashboardUrl) {
        Locale l = locale(locale);
        return new Notice(text(l, "alert.title.test", project),
                List.of(text(l, "alert.line.test"), "", text(l, "alert.line.dashboard", dashboardUrl)), Notice.Tone.INFO);
    }

    private String title(Report report, Locale locale) {
        List<ReportLine> lines = report.lines();
        List<ReportLine> changed = lines.stream().filter(l -> l.change() != Change.NONE).toList();
        List<UnreachableLine> boxes = report.unreachable().stream().filter(u -> u.change() != Change.NONE).toList();
        long down = lines.stream().filter(l -> l.status().down()).count()
                + report.unreachable().stream().filter(u -> u.change() != Change.CAME_BACK).count();
        long warnings = lines.stream().filter(l -> l.status().warning()).count();
        String slot = DateTimeFormatter.ofPattern("HH:mm").withZone(report.zone()).format(report.slot());
        String suffix = text(locale, "report.title.suffix", slot);
        // nothing down and no warning: only the project and the time (the lines say what came back)
        if (down == 0 && warnings == 0) {
            return report.project() + " " + suffix;
        }
        String head;
        // the title only states the status ("Google Cloud Run is down"), never "went down" / "came back"
        if (boxes.size() == 1 && changed.isEmpty() && boxes.getFirst().change() != Change.CAME_BACK) {
            head = text(locale, "report.title.provider-unreachable", report.project(), boxes.getFirst().provider());
        } else if (changed.size() == 1 && boxes.isEmpty() && (changed.getFirst().status().down()
                || changed.getFirst().change() == Change.WARNED)) {
            ReportLine only = changed.getFirst();
            String code = only.status().down() ? "report.title.component-down" : "report.title.component-warning";
            head = text(locale, code, report.project(), only.product());
        } else if (down == 0) {
            head = text(locale, "report.title.warnings", report.project(), warnings);
        } else {
            head = text(locale, "report.title.down", report.project(), down);
        }
        return head + " " + suffix;
    }

    // A product worth its own line: it changed, or it is down or has a warning
    private static boolean news(ReportLine line) {
        return line.change() != Change.NONE || line.status().down() || line.status().warning();
    }

    private static int group(ReportLine line) {
        if (line.change() != Change.NONE) {
            return 0;
        }
        return line.status().down() ? 1 : line.status().warning() ? 2 : 3;
    }

    // "Google Cloud Run · HTTP 503 · down since Nov 21, 05:00" (indented under its provider)
    private String line(ReportLine line, ZoneId zone, Locale locale) {
        String text = line.product();
        if (line.detail() != null) {
            text += " · " + detail(line.detail(), locale);
        }
        if (line.status().down() && line.downSince() != null) {
            text += " " + text(locale, "report.line.down-since", time(line.downSince(), zone, locale));
        }
        if (line.change() == Change.CAME_BACK && line.downFor() != null) {
            text += " " + text(locale, "report.line.down-for", duration(line.downFor()));
        }
        if (line.change() == Change.CLEARED) {
            text += " " + text(locale, "report.line.cleared");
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
