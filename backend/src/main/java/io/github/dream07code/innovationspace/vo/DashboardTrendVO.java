package io.github.dream07code.innovationspace.vo;

/** 看板趋势条目：按业务日（UTC+8）聚合的日报提交、评分完成与加分。 */
public record DashboardTrendVO(
        String date,
        int dailySubmitted,
        int dailyScored,
        int pointsAdded) {
}
