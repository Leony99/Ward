package com.leonycosta.ward.check;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

// Builds the HTTP checker: 10 s to connect and for the response to arrive.
@Configuration
public class CheckConfig {

    static final Duration TIMEOUT = Duration.ofSeconds(10);

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    Checker httpChecker(SsrfGuard ssrfGuard, Clock clock) {
        return new HttpChecker(ssrfGuard, TIMEOUT, clock);
    }
}
