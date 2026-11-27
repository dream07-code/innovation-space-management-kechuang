package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/**
 * 我的排名。rank 为 null 表示本轮统计窗口内未上榜（月度榜只收当月有流水的人），
 * overallCount/directionCount 始终是榜单集合的总人数——两者口径一致，
 * 不会出现「4 / 3」这种名次大于总人数的结果。
 */
public record MyRankingVO(
        String memberId,
        String directionId,
        String period,
        String month,
        long points,
        Long overallRank,
        Long directionRank,
        int overallCount,
        int directionCount,
        boolean eligible,
        OffsetDateTime asOf) {
}
