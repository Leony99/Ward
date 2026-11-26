package com.leonycosta.ward.project;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// A monitored project (e.g. Pack) and the providers connected to it (the boxes of its card).
@Entity
@Table(name = "project")
@Getter
@Setter
@NoArgsConstructor
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // owner: every query filters by it (another person's project answers 404)
    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    // the connected providers (the boxes of the map, phase 2), in box order; removing one deletes its products
    @OneToMany(mappedBy = "project", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<ProjectProvider> providers = new ArrayList<>();

    // When the project is checked (see Schedule); kept as plain columns, read and written through getSchedule/setSchedule
    @Getter(lombok.AccessLevel.NONE)
    @Setter(lombok.AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_type", nullable = false)
    private ScheduleType scheduleType = ScheduleType.INTERVAL;

    @Getter(lombok.AccessLevel.NONE)
    @Setter(lombok.AccessLevel.NONE)
    @Column(name = "interval_minutes")
    private Integer intervalMinutes = 60;

    // "06:00,18:00"
    @Getter(lombok.AccessLevel.NONE)
    @Setter(lombok.AccessLevel.NONE)
    @Column(name = "daily_times")
    private String dailyTimes;

    @Getter(lombok.AccessLevel.NONE)
    @Setter(lombok.AccessLevel.NONE)
    @Column(name = "time_zone", nullable = false)
    private String timeZone = "America/Sao_Paulo";

    @Enumerated(EnumType.STRING)
    @Column(name = "report_mode", nullable = false)
    private ReportMode reportMode = ReportMode.CHANGES;

    // the card's place on the dashboard (0 = first), chosen by dragging
    @Column(nullable = false)
    private int position;

    public Project(UUID ownerId) {
        this.ownerId = ownerId;
    }

    public Schedule getSchedule() {
        List<LocalTime> times = dailyTimes == null || dailyTimes.isBlank()
                ? List.of()
                : Arrays.stream(dailyTimes.split(",")).map(LocalTime::parse).toList();
        return new Schedule(scheduleType, intervalMinutes, times, ZoneId.of(timeZone));
    }

    public void setSchedule(Schedule schedule) {
        this.scheduleType = schedule.type();
        boolean daily = schedule.type() == ScheduleType.DAILY;
        this.intervalMinutes = daily ? null : schedule.intervalMinutes();
        this.dailyTimes = daily
                ? String.join(",", schedule.dailyTimes().stream().sorted().map(LocalTime::toString).toList())
                : null;
        this.timeZone = schedule.zone().getId();
    }
}
