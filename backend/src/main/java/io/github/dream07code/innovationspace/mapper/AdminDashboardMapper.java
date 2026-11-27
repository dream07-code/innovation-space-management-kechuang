package io.github.dream07code.innovationspace.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 管理员看板（/dashboard/admin）的只读聚合。SQL 口径与旧实现逐字一致，只做参数化。 */
@Mapper
public interface AdminDashboardMapper {

    /** 人员构成统计（一行四列）。 */
    record OverviewCountRow(
            Long totalStudents,
            Long activeStudents,
            Long directionLeaders,
            Long removedStudents) {}

    /** 按业务日（UTC+8）聚合的趋势行。 */
    record TrendRow(
            LocalDate businessDay,
            Long dailySubmitted,
            Long dailyScored,
            Long pointsAdded) {}

    /** 方向对比行：活跃人数、提交数、正向积分合计与三类待办。 */
    record DirectionStatRow(
            Long id,
            String name,
            Long activeStudents,
            Long dailySubmitted,
            Long weeklySubmitted,
            Long pointsTotal,
            Long failedAi,
            Long pendingReview,
            Long pendingOj) {}

    /** 待关注条目行。 */
    record AttentionRow(
            Long memberId,
            String displayName,
            String directionName,
            LocalDateTime occurredAt,
            String status) {}

    /** 近期动态行（审计与考核审计共用）。 */
    record ActivityRow(String summary, LocalDateTime occurredAt) {}

    OverviewCountRow selectOverviewCounts();

    long countDailySubmitted(@Param("startUtc") LocalDateTime startUtc, @Param("endUtc") LocalDateTime endUtc);

    long countWeeklySubmitted(@Param("startUtc") LocalDateTime startUtc, @Param("endUtc") LocalDateTime endUtc);

    long countTodayDaily(@Param("businessDay") LocalDate businessDay);

    long countPendingAi();

    long countFailedAi();

    long countPendingReview();

    long countPendingOj();

    List<TrendRow> selectTrends(
            @Param("startUtc") LocalDateTime startUtc, @Param("endUtc") LocalDateTime endUtc);

    List<DirectionStatRow> selectDirectionStats(
            @Param("startUtc") LocalDateTime startUtc, @Param("endUtc") LocalDateTime endUtc);

    List<AttentionRow> selectAttentionFailed();

    List<AttentionRow> selectAttentionPendingReview();

    List<AttentionRow> selectAttentionPendingOj();

    List<AttentionRow> selectAttentionInactivity(@Param("beforeDay") LocalDate beforeDay);

    List<ActivityRow> selectRecentAudit();

    List<ActivityRow> selectRecentAssessmentAudit();
}
