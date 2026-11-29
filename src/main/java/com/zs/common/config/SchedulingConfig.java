package com.zs.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables scheduled jobs (e.g. the daily shelf-life check). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
