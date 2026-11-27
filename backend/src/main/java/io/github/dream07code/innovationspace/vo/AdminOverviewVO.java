package io.github.dream07code.innovationspace.vo;

/** 管理员看板总览。完成率按「天数 × 活跃学生数」为分母，保留两位小数。 */
public record AdminOverviewVO(
        long activeStudents,
        long totalStudents,
        long directionLeaders,
        long removedStudents,
        long todayDailySubmitted,
        double dailyCompletionRate,
        double weeklyCompletionRate,
        long pendingAi,
        long failedAi,
        long pendingReview,
        long pendingOj) {
}
