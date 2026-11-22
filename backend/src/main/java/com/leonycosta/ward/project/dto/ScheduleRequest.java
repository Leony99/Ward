package com.leonycosta.ward.project.dto;

import com.leonycosta.ward.project.ScheduleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

// When the project is checked. INTERVAL uses intervalMinutes (15, 30, 60, 120, 360 or 720); DAILY uses dailyTimes
// (1 to 6 different "HH:MM", minutes in steps of 5). timeZone: IANA name, sent by the browser.
// The other rules are in ProjectService (error.schedule.*).
public record ScheduleRequest(
        @NotNull ScheduleType type,
        Integer intervalMinutes,
        List<String> dailyTimes,
        @NotBlank String timeZone) {
}
