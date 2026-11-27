package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/** 学生看板的近期报告：草稿可编辑（editable=true），已提交只读。 */
public record StudentReportVO(
        String reportId,
        String reportType,
        String status,
        String scoreStatus,
        OffsetDateTime submittedAt,
        boolean editable) {
}
