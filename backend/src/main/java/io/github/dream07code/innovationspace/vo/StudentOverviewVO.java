package io.github.dream07code.innovationspace.vo;

/** 学生看板总览。rank 为 null 表示本人不在榜集合里（如月度榜无当月流水）。 */
public record StudentOverviewVO(
        long points,
        Long overallRank,
        Long directionRank,
        Integer daysSinceLastDaily,
        String dailyStatus,
        String weeklyStatus,
        long pendingOj) {
}
