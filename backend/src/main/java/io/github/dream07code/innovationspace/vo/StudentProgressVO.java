package io.github.dream07code.innovationspace.vo;

/** 学生学习进度：统计窗口内提交数对目标数（天数）、窗口内正向加分与距上次日报天数。 */
public record StudentProgressVO(
        long dailySubmitted,
        int dailyTarget,
        long weeklySubmitted,
        int weeklyTarget,
        long pointsAdded,
        Integer daysSinceLastDaily) {
}
