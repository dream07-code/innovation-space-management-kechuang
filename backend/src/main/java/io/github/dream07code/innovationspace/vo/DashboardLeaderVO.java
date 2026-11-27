package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 方向负责人看板：总览 + 学生明细 + 趋势 + 待关注 + 方向内排行预览。 */
public record DashboardLeaderVO(
        String range,
        LeaderOverviewVO overview,
        List<LeaderStudentVO> students,
        List<DashboardTrendVO> trends,
        List<DashboardAttentionVO> attention,
        List<LeaderRankingPreviewVO> rankingPreview) {
}
