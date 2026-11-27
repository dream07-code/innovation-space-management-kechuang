package io.github.dream07code.innovationspace.vo;

/** 负责人看板总览。pointsTotal 是窗口内正向加分的合计（不含冲正扣减）。 */
public record LeaderOverviewVO(
        long activeStudents,
        long totalStudents,
        long todayDailySubmitted,
        double dailyCompletionRate,
        double weeklyCompletionRate,
        long pendingAi,
        long failedAi,
        long pendingReview,
        long pendingOj,
        long pointsTotal) {
}
