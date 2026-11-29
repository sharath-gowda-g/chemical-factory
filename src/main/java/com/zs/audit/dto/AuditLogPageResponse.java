package com.zs.audit.dto;

import com.zs.audit.model.AuditLogEntry;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Page;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One page of the audit trail, newest first.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogPageResponse {

    private List<Entry> content;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Entry {
        private Long id;
        private LocalDateTime occurredAt;
        private String actorEmail;
        private String actorRole;
        private String action;
        private String entityType;
        private String entityId;
        private String details;
        private String ipAddress;
    }

    public static AuditLogPageResponse from(Page<AuditLogEntry> page) {
        return AuditLogPageResponse.builder()
                .content(page.getContent().stream().map(a -> Entry.builder()
                        .id(a.getId())
                        .occurredAt(a.getOccurredAt())
                        .actorEmail(a.getActorEmail())
                        .actorRole(a.getActorRole())
                        .action(a.getAction())
                        .entityType(a.getEntityType())
                        .entityId(a.getEntityId())
                        .details(a.getDetails())
                        .ipAddress(a.getIpAddress())
                        .build()).toList())
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }
}
