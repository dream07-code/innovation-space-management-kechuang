package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/** 学生看板的近期积分流水（前 10 条）。reason 目前固定为 null，保留字段位。 */
public record StudentPointVO(
        String entryId,
        Integer delta,
        String source,
        String reason,
        OffsetDateTime effectiveAt) {
}
