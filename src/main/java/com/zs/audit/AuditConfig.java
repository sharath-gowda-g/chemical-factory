package com.zs.audit;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Orders the transaction interceptor ahead of {@link AuditAspect} (which runs at
 * {@link Ordered#LOWEST_PRECEDENCE}), so transactions wrap auditing: an audit entry commits or
 * rolls back together with the change it describes. Replaces Spring Boot's default
 * transaction-management configuration with the same proxy settings plus an explicit order.
 */
@Configuration
@EnableTransactionManagement(proxyTargetClass = true, order = Ordered.LOWEST_PRECEDENCE - 100)
public class AuditConfig {
}
