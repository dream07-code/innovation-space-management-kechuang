package io.github.dream07code.innovationspace.vo;

/** 学生看板的排名概览：与成绩页同一口径（ACTIVE 学生全量，Java 侧计算名次）。 */
public record StudentRankingVO(
        Long overallRank,
        int overallCount,
        Long directionRank,
        int directionCount,
        boolean eligible) {
}
