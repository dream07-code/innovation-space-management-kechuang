package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 学院管理员看板：总览 + 趋势 + 方向对比 + 待关注 + 近期动态。 */
public record DashboardAdminVO(
        String range,
        AdminOverviewVO overview,
        List<DashboardTrendVO> trends,
        List<DirectionStatVO> directions,
        List<DashboardAttentionVO> attention,
        List<DashboardActivityVO> recentActivity) {
}
