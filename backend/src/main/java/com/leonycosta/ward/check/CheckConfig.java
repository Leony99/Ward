package com.leonycosta.ward.check;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

// Ward's clock (UTC); the tests swap it for one they move by hand.
@Configuration
public class CheckConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
