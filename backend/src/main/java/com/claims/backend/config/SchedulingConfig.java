package com.claims.backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on scheduled jobs, such as sending queued emails. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
