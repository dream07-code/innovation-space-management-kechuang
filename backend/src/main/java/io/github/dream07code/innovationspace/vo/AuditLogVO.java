package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/** 审计日志条目（管理端查询页）。detail 不下发，原因和摘要已经足够展示。 */
public record AuditLogVO(
        String id,
        String actorUserId,
        String action,
        String resourceType,
        String resourceId,
        String reason,
        String summary,
        OffsetDateTime occurredAt) {
}
