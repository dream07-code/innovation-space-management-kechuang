package io.github.dream07code.innovationspace.service.impl;

import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.businessDate;
import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.utcEndExclusive;
import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.utcStart;

import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.dto.DashboardRange;
import io.github.dream07code.innovationspace.mapper.PointLedgerMapper;
import io.github.dream07code.innovationspace.mapper.StudentDashboardMapper;
import io.github.dream07code.innovationspace.mapper.StudentDashboardMapper.AssessmentRow;
import io.github.dream07code.innovationspace.mapper.StudentDashboardMapper.PointRow;
import io.github.dream07code.innovationspace.mapper.StudentDashboardMapper.RankRow;
import io.github.dream07code.innovationspace.mapper.StudentDashboardMapper.ReportRow;
import io.github.dream07code.innovationspace.mapper.StudentDashboardMapper.StudentMemberRow;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.DashboardStudentService;
import io.github.dream07code.innovationspace.vo.DashboardStudentVO;
import io.github.dream07code.innovationspace.vo.StudentAssessmentVO;
import io.github.dream07code.innovationspace.vo.StudentOverviewVO;
import io.github.dream07code.innovationspace.vo.StudentPointVO;
import io.github.dream07code.innovationspace.vo.StudentProgressVO;
import io.github.dream07code.innovationspace.vo.StudentRankingVO;
import io.github.dream07code.innovationspace.vo.StudentReportVO;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 学生看板。排名沿用旧口径：全量 ACTIVE 学生按累计积分排（同分并列），Java 侧算名次；
 * 未发布成绩的考核不下发分数，避免首页提前暴露成绩。
 */
@Service
public class DashboardStudentServiceImpl implements DashboardStudentService {

    private final StudentDashboardMapper dashboard;
    private final PointLedgerMapper ledger;
    private final Clock clock;

    public DashboardStudentServiceImpl(StudentDashboardMapper dashboard, PointLedgerMapper ledger, Clock clock) {
        this.dashboard = dashboard;
        this.ledger = ledger;
        this.clock = clock;
    }

    @Override
    public DashboardStudentVO summary(SessionPrincipal actor, String rangeValue) {
        if (!"STUDENT".equals(actor.role()) || actor.memberId() == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
        DashboardRange range = DashboardRange.parse(rangeValue, DashboardRange.lastDays("7d", clock));
        long memberId = actor.memberId();
        StudentMemberRow member = dashboard.selectStudentMember(memberId);
        if (member == null) {
            throw ApiException.notFound();
        }
        return new DashboardStudentVO(
                range.raw(),
                overview(memberId, member, range),
                progress(memberId, range),
                reports(memberId),
                assessments(memberId, member.directionId()),
                recentPoints(memberId),
                ranking(memberId, member.directionId(), "ACTIVE".equals(member.membershipStatus())));
    }

    private StudentOverviewVO overview(long memberId, StudentMemberRow member, DashboardRange range) {
        var last = dashboard.selectLastReportTimes(memberId);
        // 该查询是聚合（MAX…），恒返回一行；学生从未提交过报告时整行全 NULL，
        // 而 MyBatis 对“所有映射列都为 null”的记录返回 null（returnInstanceForEmptyRow 默认 false），
        // 所以这里必须按“没有上次提交”处理，不能直接链式取值。
        var lastDaily = last == null ? null : last.lastDaily();
        var lastWeekly = last == null ? null : last.lastWeekly();
        LocalDate today = range.toInclusive();
        Integer daysSinceDaily = daysSince(lastDaily, today);
        Integer daysSinceWeekly = daysSince(lastWeekly, today);
        var ranks = ranking(memberId, member.directionId(), "ACTIVE".equals(member.membershipStatus()));
        return new StudentOverviewVO(
                ledger.sumDelta(memberId, null, null),
                ranks.overallRank(),
                ranks.directionRank(),
                daysSinceDaily,
                daysSinceDaily != null && daysSinceDaily == 0 ? "SUBMITTED" : "MISSING",
                daysSinceWeekly != null && daysSinceWeekly == 0 ? "SUBMITTED" : "MISSING",
                dashboard.countPendingOj(memberId));
    }

    private StudentProgressVO progress(long memberId, DashboardRange range) {
        long daily = dashboard.countDailySubmitted(memberId, utcStart(range), utcEndExclusive(range));
        long weekly = dashboard.countWeeklySubmitted(memberId, utcStart(range), utcEndExclusive(range));
        long pointsAdded = dashboard.sumPointsAdded(memberId, utcStart(range), utcEndExclusive(range));
        return new StudentProgressVO(
                daily,
                range.days(),
                weekly,
                Math.max(1, (range.days() + 6) / 7),
                pointsAdded,
                daysSince(dashboard.selectLastDailySubmitted(memberId), range.toInclusive()));
    }

    private List<StudentReportVO> reports(long memberId) {
        List<StudentReportVO> result = new ArrayList<>();
        for (ReportRow row : dashboard.selectRecentReports(memberId)) {
            result.add(new StudentReportVO(
                    String.valueOf(row.id()),
                    row.reportType(),
                    row.status(),
                    row.scoreStatus(),
                    TimeFormat.toOffset(row.firstSubmittedAt()),
                    "DRAFT".equals(row.status())));
        }
        return result;
    }

    private List<StudentAssessmentVO> assessments(long memberId, long directionId) {
        List<StudentAssessmentVO> result = new ArrayList<>();
        for (AssessmentRow row : dashboard.selectAssessments(memberId, directionId)) {
            // 与成绩页同一口径：未发布时不下发分数，避免首页提前暴露成绩。
            boolean published = row.resultsPublishedAt() != null;
            result.add(new StudentAssessmentVO(
                    String.valueOf(row.id()),
                    row.title(),
                    row.status(),
                    published,
                    row.submissionStatus() == null ? "NONE" : row.submissionStatus(),
                    row.technicalVerdict(),
                    published ? row.finalScore() : null,
                    row.scoreSource() == null ? "PENDING" : row.scoreSource()));
        }
        return result;
    }

    private List<StudentPointVO> recentPoints(long memberId) {
        List<StudentPointVO> result = new ArrayList<>();
        for (PointRow row : dashboard.selectRecentPoints(memberId)) {
            result.add(new StudentPointVO(
                    String.valueOf(row.id()),
                    row.delta(),
                    row.source(),
                    null,
                    TimeFormat.toOffset(row.businessEffectiveAt())));
        }
        return result;
    }

    /** 全量 ACTIVE 学生按累计积分排（同分并列），再按方向单独排一次；本人不在列表时不给名次。 */
    private StudentRankingVO ranking(long memberId, long currentDirection, boolean membershipActive) {
        List<RankRow> ranked = dashboard.selectActiveStudentPoints();
        // directionCount 无条件计算：本人即使不在榜集合里（如被移出），前端仍需展示方向人数。
        int directionCount = directionCount(ranked, currentDirection);
        var out = new StudentRankingVO(null, ranked.size(), null, directionCount, membershipActive);
        int previousRank = 0;
        long previousPoints = Long.MIN_VALUE;
        for (int i = 0; i < ranked.size(); i++) {
            RankRow row = ranked.get(i);
            long points = row.points();
            int rank = points == previousPoints ? previousRank : i + 1;
            previousPoints = points;
            previousRank = rank;
            if (row.id() != memberId) {
                continue;
            }
            out = new StudentRankingVO((long) rank, ranked.size(), directionRank(memberId, currentDirection, ranked),
                    directionCount, membershipActive);
            break;
        }
        return out;
    }

    private int directionCount(List<RankRow> ranked, long directionId) {
        int count = 0;
        for (RankRow row : ranked) {
            if (row.directionId() == directionId) {
                count++;
            }
        }
        return count;
    }

    /** 方向内名次：过滤方向后按积分降序、id 升序，同分并列。 */
    private Long directionRank(long memberId, long directionId, List<RankRow> ranked) {
        List<RankRow> directionRanked = ranked.stream()
                .filter(row -> row.directionId() == directionId)
                .sorted(Comparator.comparingLong(RankRow::points).reversed()
                        .thenComparingLong(RankRow::id))
                .toList();
        int previousRank = 0;
        long previousPoints = Long.MIN_VALUE;
        for (int j = 0; j < directionRanked.size(); j++) {
            RankRow row = directionRanked.get(j);
            int rankValue = row.points() == previousPoints ? previousRank : j + 1;
            previousPoints = row.points();
            previousRank = rankValue;
            if (row.id() == memberId) {
                return (long) rankValue;
            }
        }
        return null;
    }

    /** 距上次提交的日历天数（业务时区）；从未提交返回 null。 */
    private Integer daysSince(java.time.LocalDateTime lastSubmittedUtc, LocalDate today) {
        if (lastSubmittedUtc == null) {
            return null;
        }
        LocalDate date = businessDate(lastSubmittedUtc);
        return (int) ChronoUnit.DAYS.between(date, today);
    }
}
