package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/** /points/me 的响应：总积分、当月积分与统计时间。 */
public record PointsSummaryVO(
        String memberId,
        long totalPoints,
        String month,
        long monthlyPoints,
        OffsetDateTime asOf) {
}
