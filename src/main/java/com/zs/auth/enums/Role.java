package com.zs.auth.enums;

/**
 * Roles for Role-Based Access Control (RBAC) in Chemical-Factory.
 */
public enum Role {
    ROLE_MANUFACTURER,
    ROLE_CUSTOMER,
    ROLE_ADMIN,
    /** Raw material supplier: read-only access to the purchase orders placed with its company. */
    ROLE_SUPPLIER
}
