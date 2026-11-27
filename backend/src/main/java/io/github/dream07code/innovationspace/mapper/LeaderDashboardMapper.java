package io.github.dream07code.innovationspace.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 方向负责人看板（/dashboard/leader）的只读聚合，全部查询限定在负责人所辖方向内。 */
@Mapper
public interface LeaderDashboardMapper {

    /** 负责人看板的学生明细：本人最后一次日报/周报提交时间与累计正向积分。 */
    record LeaderStudentRow(
            Long id,
            String name,
            String membershipStatus,
            Long directionId,
            String directionName,
            LocalDateTime lastDailyAt,
            LocalDateTime lastWeeklyAt,
            Long points) {}

    record TrendRow(
            LocalDate businessDay,
            Long dailySubmitted,
            Long dailyScored,
            Long pointsAdded) {}

    record AttentionRow(
            Long memberId,
            String displayName,
            String directionName,
            LocalDateTime occurredAt,
            String status) {}

    long countActiveStudents(@Param("scopes") List<Long> scopes);

    long countAllStudents(@Param("scopes") List<Long> scopes);

    long countDailySubmitted(
            @Param("scopes") List<Long> scopes,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    long countWeeklySubmitted(
            @Param("scopes") List<Long> scopes,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    long countTodayDaily(@Param("scopes") List<Long> scopes, @Param("businessDay") LocalDate businessDay);

    long countPendingAi(@Param("scopes") List<Long> scopes);

    long countFailedAi(@Param("scopes") List<Long> scopes);

    long countPendingReview(@Param("scopes") List<Long> scopes);

    long countPendingOj(@Param("scopes") List<Long> scopes);

    long sumPointsAdded(
            @Param("scopes") List<Long> scopes,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    List<LeaderStudentRow> selectStudents(@Param("scopes") List<Long> scopes);

    List<TrendRow> selectTrends(
            @Param("scopes") List<Long> scopes,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    List<AttentionRow> selectAttentionFailed(@Param("scopes") List<Long> scopes);

    List<AttentionRow> selectAttentionPendingReview(@Param("scopes") List<Long> scopes);

    List<AttentionRow> selectAttentionPendingOj(@Param("scopes") List<Long> scopes);
}
