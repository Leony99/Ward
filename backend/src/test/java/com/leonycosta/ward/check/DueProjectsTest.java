package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.RunReason;
import com.leonycosta.ward.project.ReportMode;
import com.leonycosta.ward.project.Schedule;
import com.leonycosta.ward.project.ScheduleType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Which projects run on a tick, and why: a slot between the previous tick and now (SCHEDULED), just saved (SAVED),
// or a component without status since Ward started (WARMUP).
class DueProjectsTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    // 06:00 and 06:05 in São Paulo
    private static final Instant SIX = Instant.parse("2026-11-21T09:00:00Z");
    private static final Instant SIX_FIVE = Instant.parse("2026-11-21T09:05:00Z");

    private static MonitoredProject daily(String time) {
        UUID projectId = UUID.randomUUID();
        Schedule schedule = new Schedule(ScheduleType.DAILY, null, List.of(LocalTime.parse(time)), SAO_PAULO);
        MonitoredComponent component = new MonitoredComponent(UUID.randomUUID(), "API", "https://8.8.8.8/", projectId,
                "Pack", UUID.randomUUID());
        return new MonitoredProject(projectId, "Pack", UUID.randomUUID(), schedule, ReportMode.CHANGES,
                List.of(component));
    }

    private static List<Run> pick(MonitoredProject p, Instant previous, Instant now, Set<UUID> saved,
                                  boolean hasState) {
        return DueProjects.pick(List.of(p), previous, now, saved, id -> hasState);
    }

    @Test
    void slotInTheWindowIsScheduled() {
        MonitoredProject p = daily("06:00");

        List<Run> runs = pick(p, SIX.minusSeconds(300), SIX, Set.of(), true);

        assertThat(runs).singleElement().satisfies(r -> {
            assertThat(r.reason()).isEqualTo(RunReason.SCHEDULED);
            assertThat(r.slot()).isEqualTo(SIX);
        });
    }

    @Test
    void savedProjectWithoutSlotRunsAsSaved() {
        MonitoredProject p = daily("18:00");

        List<Run> runs = pick(p, SIX, SIX_FIVE, Set.of(p.projectId()), true);

        assertThat(runs).singleElement().satisfies(r -> {
            assertThat(r.reason()).isEqualTo(RunReason.SAVED);
            assertThat(r.slot()).isEqualTo(SIX_FIVE);
        });
    }

    @Test
    void componentWithoutStateRunsAsWarmUp() {
        MonitoredProject p = daily("18:00");

        assertThat(pick(p, SIX, SIX_FIVE, Set.of(), false))
                .singleElement().extracting(Run::reason).isEqualTo(RunReason.WARMUP);
    }

    @Test
    void nothingToDo() {
        assertThat(pick(daily("18:00"), SIX, SIX_FIVE, Set.of(), true)).isEmpty();
    }

    @Test
    void scheduledWinsOverSaved() {
        MonitoredProject p = daily("06:05");

        assertThat(pick(p, SIX, SIX_FIVE, Set.of(p.projectId()), false))
                .singleElement().extracting(Run::reason).isEqualTo(RunReason.SCHEDULED);
    }
}
