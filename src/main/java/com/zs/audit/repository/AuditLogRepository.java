package com.zs.audit.repository;

import com.zs.audit.model.AuditLogEntry;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

/**
 * Audit trail storage. Only the audit module may use it.
 */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLogEntry, Long>, JpaSpecificationExecutor<AuditLogEntry> {

    /**
     * Filters built only from the criteria actually given, so no untyped null parameters reach the
     * database (PostgreSQL cannot infer their type).
     */
    static Specification<AuditLogEntry> matching(String action, String entityType, String actorEmail) {
        Specification<AuditLogEntry> spec = (root, query, cb) -> cb.conjunction();
        if (action != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("action"), action));
        }
        if (entityType != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("entityType"), entityType));
        }
        if (actorEmail != null) {
            String actor = actorEmail.toLowerCase();
            spec = spec.and((root, query, cb) -> cb.equal(cb.lower(root.get("actorEmail")), actor));
        }
        return spec;
    }
}
