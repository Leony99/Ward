package com.leonycosta.ward.project.dto;

import com.leonycosta.ward.project.Schedule;
import com.leonycosta.ward.project.ScheduleType;

import java.time.LocalTime;
import java.util.List;

// The project's schedule as the screen sees it: dailyTimes as "HH:MM", sorted (empty for INTERVAL).
public record ScheduleResponse(ScheduleType type, Integer intervalMinutes, List<String> dailyTimes, String timeZone) {

    public static ScheduleResponse of(Schedule schedule) {
        return new ScheduleResponse(schedule.type(), schedule.intervalMinutes(),
                schedule.dailyTimes().stream().map(LocalTime::toString).toList(), schedule.zone().getId());
    }
}
