package io.github.dream07code.innovationspace.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 学生看板（/dashboard/student）的只读聚合，全部按本人 memberId 过滤。 */
@Mapper
public interface StudentDashboardMapper {

    record StudentMemberRow(Long directionId, String membershipStatus) {}

    record LastReportRow(LocalDateTime lastDaily, LocalDateTime lastWeekly) {}

    record ReportRow(
            Long id,
            String reportType,
            String status,
            String scoreStatus,
            LocalDateTime firstSubmittedAt) {}

    /** 一场考核取本人最后一次提交（ROW_NUMBER 去重），联结果表出成绩字段。 */
    record AssessmentRow(
            Long id,
            String title,
            String status,
            LocalDateTime resultsPublishedAt,
            String submissionStatus,
            String technicalVerdict,
            Integer finalScore,
            String scoreSource) {}

    record PointRow(Long id, Integer delta, String source, LocalDateTime businessEffectiveAt) {}

    /** 全量 ACTIVE 学生（id、方向、累计积分）：排名在 Java 侧按旧口径计算。 */
    record RankRow(Long id, Long directionId, Long points) {}

    StudentMemberRow selectStudentMember(@Param("memberId") long memberId);

    long countPendingOj(@Param("memberId") long memberId);

    LastReportRow selectLastReportTimes(@Param("memberId") long memberId);

    long countDailySubmitted(
            @Param("memberId") long memberId,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    long countWeeklySubmitted(
            @Param("memberId") long memberId,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    long sumPointsAdded(
            @Param("memberId") long memberId,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc);

    LocalDateTime selectLastDailySubmitted(@Param("memberId") long memberId);

    List<ReportRow> selectRecentReports(@Param("memberId") long memberId);

    List<AssessmentRow> selectAssessments(
            @Param("memberId") long memberId, @Param("directionId") long directionId);

    List<PointRow> selectRecentPoints(@Param("memberId") long memberId);

    List<RankRow> selectActiveStudentPoints();

    boolean selectMembershipActive(@Param("memberId") long memberId);
}
