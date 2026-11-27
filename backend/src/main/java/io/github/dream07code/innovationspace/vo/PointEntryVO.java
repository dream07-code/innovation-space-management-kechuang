package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/**
 * 积分流水条目。reason 是按 source 翻译出来的展示文案（积分流水写库不存原因）；
 * 报告关联流水带 reportId/reportVersion，考核奖励等没有关联时为 null。
 */
public record PointEntryVO(
        String id,
        String memberId,
        String reportType,
        String reportId,
        Integer reportVersion,
        int delta,
        String source,
        String reason,
        OffsetDateTime effectiveAt,
        OffsetDateTime recordedAt,
        String ruleVersion) {
}
