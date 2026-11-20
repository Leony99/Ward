package com.leonycosta.ward.check;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

// Development only (local profile, ward.check.scheduled=true): Ward triggers the check itself every minute, playing
// Cloud Scheduler's role. Off in production.
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "ward.check.scheduled", havingValue = "true")
public class ScheduledCheck {

    private final CheckService service;

    public ScheduledCheck(CheckService service) {
        this.service = service;
    }

    // fixedDelay: the next cycle starts 1 min after the previous one FINISHED (never two at the same time)
    @Scheduled(initialDelay = 5_000, fixedDelay = 60_000)
    void check() {
        service.checkAll();
    }
}
