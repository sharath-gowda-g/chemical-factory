package com.zs.audit;

import com.zs.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * Writes an audit entry for every successful call to an {@link Audited} method.
 * <p>
 * Ordered after the transaction interceptor (see {@link AuditConfig}), so the entry is written
 * inside the business transaction. An auditing problem is logged but never fails the operation.
 */
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
@Slf4j
public class AuditAspect {

    private static final ExpressionParser PARSER = new SpelExpressionParser();
    private static final ParameterNameDiscoverer PARAMETER_NAMES = new DefaultParameterNameDiscoverer();

    private final AuditService auditService;

    @AfterReturning(pointcut = "@annotation(audited)", returning = "result")
    public void recordAudit(JoinPoint joinPoint, Audited audited, Object result) {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        MethodBasedEvaluationContext context =
                new MethodBasedEvaluationContext(null, method, joinPoint.getArgs(), PARAMETER_NAMES);
        context.setVariable("result", result);

        Object entityId = audited.entityId().isEmpty() ? idOf(result) : evaluate(audited.entityId(), context, method);
        Object details = audited.details().isEmpty() ? null : evaluate(audited.details(), context, method);

        auditService.record(audited.action(), audited.entityType(), entityId, details != null ? details.toString() : null);
    }

    private static Object evaluate(String expression, MethodBasedEvaluationContext context, Method method) {
        try {
            return PARSER.parseExpression(expression).getValue(context);
        } catch (RuntimeException e) {
            log.warn("Audit expression '{}' on {} failed: {}", expression, method, e.getMessage());
            return null;
        }
    }

    private static Object idOf(Object result) {
        if (result == null) {
            return null;
        }
        BeanWrapperImpl wrapper = new BeanWrapperImpl(result);
        return wrapper.isReadableProperty("id") ? wrapper.getPropertyValue("id") : null;
    }
}
