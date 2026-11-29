package com.zs.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Enables {@code @Async} methods (e.g. email dispatch). They run on Spring Boot's
 * auto-configured, bounded {@code applicationTaskExecutor}, sized via {@code spring.task.execution.*}.
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
