package io.github.dream07code.innovationspace.vo;

/** 排行榜条目。积分最高的档案代表同名成员（详见排行 SQL 的去重说明）。 */
public record RankingEntryVO(
        String memberId,
        String displayName,
        String directionId,
        String directionName,
        int points,
        int rank) {
}
