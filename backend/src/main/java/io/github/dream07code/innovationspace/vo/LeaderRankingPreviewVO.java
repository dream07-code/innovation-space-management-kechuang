package io.github.dream07code.innovationspace.vo;

/** 负责人看板的排行预览：学生明细前 10 条的方向内名次。 */
public record LeaderRankingPreviewVO(
        String memberId,
        String displayName,
        String directionId,
        String directionName,
        int points,
        Integer rank) {
}
