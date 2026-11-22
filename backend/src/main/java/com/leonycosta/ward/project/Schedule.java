package com.leonycosta.ward.project;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// When a project is checked. The slots are aligned to the clock in the project's time zone:
// "every 60 min" = 00:00, 01:00, 02:00...; "daily 06:00" = 06:00 every day.
// Daylight saving: a local time that does not exist that day is skipped; one that happens twice counts once.
public record Schedule(ScheduleType type, Integer intervalMinutes, List<LocalTime> dailyTimes, ZoneId zone) {

    public static final List<Integer> INTERVALS = List.of(15, 30, 60, 120, 360, 720);
    public static final int MAX_DAILY_TIMES = 6;

    public Schedule {
        dailyTimes = dailyTimes == null ? List.of() : List.copyOf(dailyTimes);
    }

    public static Schedule defaults() {
        return new Schedule(ScheduleType.INTERVAL, 60, List.of(), ZoneId.of("America/Sao_Paulo"));
    }

    // The latest slot in (afterExclusive, upToInclusive], if any.
    public Optional<Instant> slotIn(Instant afterExclusive, Instant upToInclusive) {
        LocalDate first = LocalDate.ofInstant(afterExclusive, zone).minusDays(1);
        LocalDate last = LocalDate.ofInstant(upToInclusive, zone).plusDays(1);
        Instant latest = null;
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            for (Instant slot : slotsOf(day)) {
                if (slot.isAfter(afterExclusive) && !slot.isAfter(upToInclusive)
                        && (latest == null || slot.isAfter(latest))) {
                    latest = slot;
                }
            }
        }
        return Optional.ofNullable(latest);
    }

    // The first slot strictly after the given moment.
    public Instant nextAfter(Instant at) {
        LocalDate day = LocalDate.ofInstant(at, zone).minusDays(1);
        for (int i = 0; i < 5; i++, day = day.plusDays(1)) {
            Instant next = null;
            for (Instant slot : slotsOf(day)) {
                if (slot.isAfter(at) && (next == null || slot.isBefore(next))) {
                    next = slot;
                }
            }
            if (next != null) {
                return next;
            }
        }
        throw new IllegalStateException("schedule without slots");
    }

    private List<Instant> slotsOf(LocalDate day) {
        List<Instant> slots = new ArrayList<>();
        for (LocalTime time : localTimes()) {
            LocalDateTime local = day.atTime(time);
            List<ZoneOffset> offsets = zone.getRules().getValidOffsets(local);
            if (!offsets.isEmpty()) {
                // in an overlap, the first occurrence only
                slots.add(local.toInstant(offsets.get(0)));
            }
        }
        return slots;
    }

    private List<LocalTime> localTimes() {
        if (type == ScheduleType.DAILY) {
            return dailyTimes;
        }
        List<LocalTime> times = new ArrayList<>();
        for (int minute = 0; minute < 24 * 60; minute += intervalMinutes) {
            times.add(LocalTime.of(minute / 60, minute % 60));
        }
        return times;
    }
}
