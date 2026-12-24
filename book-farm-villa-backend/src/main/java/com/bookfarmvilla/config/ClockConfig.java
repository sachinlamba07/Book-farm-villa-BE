package com.bookfarmvilla.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Shared clock so time-based rules (e.g. when a partner's withdrawal share
 * opens) can be tested with a fixed clock instead of the wall clock.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
