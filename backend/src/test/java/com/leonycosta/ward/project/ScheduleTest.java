package com.leonycosta.ward.project;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

// The slots of a schedule: aligned to the clock, in the project's time zone.
class ScheduleTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 21);

    private static Instant at(String time) {
        return at(DAY, time, SAO_PAULO);
    }

    private static Instant at(LocalDate day, String time, ZoneId zone) {
        return day.atTime(LocalTime.parse(time)).atZone(zone).toInstant();
    }

    private static Schedule every(int minutes) {
        return new Schedule(ScheduleType.INTERVAL, minutes, List.of(), SAO_PAULO);
    }

    private static Schedule daily(ZoneId zone, String... times) {
        return new Schedule(ScheduleType.DAILY, null, List.of(times).stream().map(LocalTime::parse).toList(), zone);
    }

    @Test
    void hourlySlotInsideTheWindow() {
        assertThat(every(60).slotIn(at("05:57"), at("06:02"))).contains(at("06:00"));
    }

    @Test
    void noSlotOutsideTheWindow() {
        assertThat(every(60).slotIn(at("06:02"), at("06:07"))).isEmpty();
    }

    @Test
    void quarterHourSlots() {
        assertThat(every(15).slotIn(at("06:12"), at("06:17"))).contains(at("06:15"));
    }

    @Test
    void twelveHourSlotsAreMidnightAndNoon() {
        assertThat(every(720).nextAfter(at("10:00"))).isEqualTo(at("12:00"));
        assertThat(every(720).nextAfter(at("12:00"))).isEqualTo(at(DAY.plusDays(1), "00:00", SAO_PAULO));
    }

    @Test
    void dailyTimes() {
        Schedule schedule = daily(SAO_PAULO, "06:00", "18:00");

        assertThat(schedule.slotIn(at("05:55"), at("06:00"))).contains(at("06:00"));
        assertThat(schedule.nextAfter(at("06:00"))).isEqualTo(at("18:00"));
        assertThat(schedule.nextAfter(at("18:30"))).isEqualTo(at(DAY.plusDays(1), "06:00", SAO_PAULO));
    }

    @Test
    void dailyMidnightAcrossTheWindow() {
        Schedule schedule = daily(SAO_PAULO, "00:00");
        Instant from = at("23:58");
        Instant to = at(DAY.plusDays(1), "00:03", SAO_PAULO);

        assertThat(schedule.slotIn(from, to)).contains(at(DAY.plusDays(1), "00:00", SAO_PAULO));
    }

    @Test
    void slotIsInTheProjectZone() {
        // 06:00 in Tokyo on the 22nd = 21:00Z on the 21st
        Instant from = Instant.parse("2026-11-21T20:58:00Z");
        Instant to = Instant.parse("2026-11-21T21:03:00Z");

        assertThat(daily(ZoneId.of("Asia/Tokyo"), "06:00").slotIn(from, to))
                .contains(Instant.parse("2026-11-21T21:00:00Z"));
        assertThat(daily(SAO_PAULO, "06:00").slotIn(from, to)).isEmpty();
    }

    @Test
    void windowEndIsInclusiveStartExclusive() {
        assertThat(every(60).slotIn(at("06:00"), at("06:05"))).isEmpty();
        assertThat(every(60).slotIn(at("05:55"), at("06:00"))).contains(at("06:00"));
    }

    @Test
    void defaultsAreHourlyInSaoPaulo() {
        assertThat(Schedule.defaults()).isEqualTo(new Schedule(ScheduleType.INTERVAL, 60, List.of(), SAO_PAULO));
        assertThat(Optional.of(Schedule.INTERVALS)).contains(List.of(15, 30, 60, 120, 360, 720));
    }
}
