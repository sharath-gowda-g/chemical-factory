package com.zs.audit.service;

import com.zs.audit.dto.AuditLogPageResponse;
import com.zs.audit.model.AuditLogEntry;
import com.zs.audit.repository.AuditLogRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/**
 * Writes and reads the audit trail.
 * <p>
 * The actor is taken from the authenticated user and the IP address from the current request.
 * Behind a reverse proxy, set {@code server.forward-headers-strategy=framework} so the client IP
 * (not the proxy's) is recorded; forwarded headers are deliberately not trusted otherwise.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    static final int MAX_PAGE_SIZE = 200;
    private static final int DETAILS_MAX = 2000;

    private final AuditLogRepository auditLogRepository;

    /** Records an action by the current user, joining the caller's transaction if there is one. */
    @Transactional
    public void record(String action, String entityType, Object entityId, String details) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean authenticated = auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName());
        save(authenticated ? auth.getName() : null, authenticated ? primaryRole(auth) : null,
                action, entityType, entityId, details);
    }

    /**
     * Records an action with an explicit actor, in its own transaction, so it is kept even when
     * the surrounding operation fails (e.g. a failed sign-in).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependently(String actorEmail, String actorRole, String action,
                                    String entityType, Object entityId, String details) {
        save(actorEmail, actorRole, action, entityType, entityId, details);
    }

    /** Newest-first page of the audit trail; blank filters are ignored. */
    @Transactional(readOnly = true)
    public AuditLogPageResponse search(String action, String entityType, String actor, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), safeSize,
                Sort.by(Sort.Direction.DESC, "occurredAt").and(Sort.by(Sort.Direction.DESC, "id")));
        return AuditLogPageResponse.from(auditLogRepository.findAll(
                AuditLogRepository.matching(blankToNull(action), blankToNull(entityType), blankToNull(actor)), pageable));
    }

    private void save(String actorEmail, String actorRole, String action, String entityType, Object entityId, String details) {
        auditLogRepository.save(AuditLogEntry.builder()
                .occurredAt(LocalDateTime.now())
                .actorEmail(truncate(actorEmail, 100))
                .actorRole(truncate(actorRole, 30))
                .action(truncate(action, 60))
                .entityType(truncate(entityType, 60))
                .entityId(entityId != null ? truncate(String.valueOf(entityId), 60) : null)
                .details(truncate(details, DETAILS_MAX))
                .ipAddress(truncate(clientIp(), 64))
                .build());
    }

    private static String primaryRole(Authentication auth) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).findFirst().orElse(null);
    }

    private static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getRemoteAddr();
        }
        return null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
