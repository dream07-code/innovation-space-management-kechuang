package io.github.dream07code.innovationspace.vo;

/** 管理员看板的方向对比条目，按活跃人数降序、方向 id 升序。 */
public record DirectionStatVO(
        String directionId,
        String directionName,
        long activeStudents,
        double dailyCompletionRate,
        double weeklyCompletionRate,
        double averagePoints,
        int pendingItems) {
}
