package com.leonycosta.ward.alert;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// The alert text, the same on every channel: a title and detail lines, in the language of the message
// (alert.* keys in messages.properties and messages_pt_BR.properties).
@Component
public class AlertText {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final MessageSource messages;

    public AlertText(MessageSource messages) {
        this.messages = messages;
    }

    // "Pack API is down — Pack" / "Pack API caiu — Pack"
    public String title(AlertMessage m) {
        return switch (m.type()) {
            case DOWN -> text(m, "alert.title.down", m.component(), m.project());
            case RECOVERED -> text(m, "alert.title.recovered", m.component(), m.project());
            case TEST -> text(m, "alert.title.test", m.project());
        };
    }

    public List<String> lines(AlertMessage m, String dashboardUrl) {
        List<String> lines = new ArrayList<>();
        switch (m.type()) {
            case DOWN -> {
                lines.add(text(m, "alert.line.address", m.url()));
                lines.add(text(m, "alert.line.reason", m.httpStatus() != null ? "HTTP " + m.httpStatus() : reason(m)));
                lines.add(text(m, "alert.line.when", time(m)));
            }
            case RECOVERED -> {
                lines.add(text(m, "alert.line.address", m.url()));
                if (m.downFor() != null) {
                    lines.add(text(m, "alert.line.down-for", duration(m.downFor())));
                }
                lines.add(text(m, "alert.line.when", time(m)));
            }
            case TEST -> lines.add(text(m, "alert.line.test"));
        }
        lines.add(text(m, "alert.line.dashboard", dashboardUrl));
        return lines;
    }

    // "7 min", "2 h 15 min" (the same in both languages)
    static String duration(Duration d) {
        long minutes = Math.max(1, d.toMinutes());
        return minutes < 60 ? minutes + " min" : (minutes / 60) + " h " + (minutes % 60) + " min";
    }

    // The checker writes short English reasons ("timed out", "host not found"...): check.error.timed-out and so on
    // translate them. An unknown reason (e.g. a raw network error) goes out as it is.
    private String reason(AlertMessage m) {
        if (m.error() == null) {
            return "";
        }
        return messages.getMessage("check.error." + m.error().replace(' ', '-'), null, m.error(), locale(m));
    }

    private String time(AlertMessage m) {
        DateTimeFormatter format = DateTimeFormatter.ofPattern(text(m, "alert.time-pattern"), locale(m)).withZone(ZONE);
        return format.format(m.at());
    }

    private String text(AlertMessage m, String code, Object... args) {
        return messages.getMessage(code, args, locale(m));
    }

    private static Locale locale(AlertMessage m) {
        return m.locale() != null ? m.locale() : Locale.ENGLISH;
    }
}
