package com.leonycosta.ward.check;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

// With ward.check.scheduled=true, Ward ticks itself every minute, playing Cloud Scheduler's role.
// Only in development (local profile): in production Cloud Scheduler calls POST /internal/check every 5 minutes,
// because Cloud Run freezes the CPU between requests and a timer of its own cannot be trusted.
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "ward.check.scheduled", havingValue = "true")
public class ScheduledCheck {

    private final CheckService service;

    public ScheduledCheck(CheckService service) {
        this.service = service;
    }

    // fixedDelay: the next tick starts 1 min after the previous one FINISHED (never two at the same time)
    @Scheduled(initialDelay = 5_000, fixedDelay = 60_000)
    void check() {
        service.tick();
    }
}
