package com.zs.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Records an audit trail entry after the annotated service method completes successfully, in the
 * same transaction as the change (so the entry and the change commit or roll back together).
 * Failed operations are not recorded.
 * <p>
 * {@link #entityId()} and {@link #details()} are SpEL expressions over the method's parameters
 * (by name, e.g. {@code #request.name}) and its return value ({@code #result}).
 * When {@link #entityId()} is empty, the result's {@code id} property is used if present.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audited {

    /** What happened, e.g. {@code PRODUCT_UPDATED}. */
    String action();

    /** Kind of record affected, e.g. {@code Product}. */
    String entityType();

    /** SpEL for the affected record's id; defaults to {@code #result.id}. */
    String entityId() default "";

    /** SpEL producing a short human-readable description; optional. */
    String details() default "";
}
