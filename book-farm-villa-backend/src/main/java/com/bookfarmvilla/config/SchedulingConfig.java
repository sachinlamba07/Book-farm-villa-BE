package com.bookfarmvilla.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables @Scheduled jobs (booking auto-complete 24 hours after partner
 * check-in). Added as a new file so existing configuration is untouched.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
