package com.zs.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * The application's notion of "now". Inject {@link Clock} instead of calling {@code now()} directly
 * where business rules depend on the date (e.g. shelf life), so tests can fix the date.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
