package io.github.dream07code.innovationspace.service.impl;

import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.rate;
import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.utcEndExclusive;
import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.utcStart;

import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.dto.DashboardRange;
import io.github.dream07code.innovationspace.mapper.LeaderDashboardMapper;
import io.github.dream07code.innovationspace.mapper.LeaderDashboardMapper.AttentionRow;
import io.github.dream07code.innovationspace.mapper.LeaderDashboardMapper.LeaderStudentRow;
import io.github.dream07code.innovationspace.mapper.LeaderDashboardMapper.TrendRow;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.DashboardLeaderService;
import io.github.dream07code.innovationspace.vo.DashboardAttentionVO;
import io.github.dream07code.innovationspace.vo.DashboardLeaderVO;
import io.github.dream07code.innovationspace.vo.DashboardTrendVO;
import io.github.dream07code.innovationspace.vo.LeaderOverviewVO;
import io.github.dream07code.innovationspace.vo.LeaderRankingPreviewVO;
import io.github.dream07code.innovationspace.vo.LeaderStudentVO;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 方向负责人看板：数据限定所辖方向（无授权即空集）。学生明细按积分排序并就地算
 * 方向内名次（同分并列），排行预览直接取明细前 10 条。
 */
@Service
public class DashboardLeaderServiceImpl implements DashboardLeaderService {

    private final LeaderDashboardMapper dashboard;
    private final Clock clock;

    public DashboardLeaderServiceImpl(LeaderDashboardMapper dashboard, Clock clock) {
        this.dashboard = dashboard;
        this.clock = clock;
    }

    @Override
    public DashboardLeaderVO summary(SessionPrincipal actor, String rangeValue) {
        if (!"DIRECTION_LEADER".equals(actor.role())) {
            throw new ApiException(403, io.github.dream07code.innovationspace.common.api.ErrorCode.FORBIDDEN);
        }
        DashboardRange range = DashboardRange.parse(rangeValue, DashboardRange.lastDays("7d", clock));
        List<Long> scopes = actor.managedDirectionIds();
        List<LeaderStudentRow> rows = dashboard.selectStudents(scopes);
        List<LeaderStudentVO> students = withDirectionRanks(rows);
        return new DashboardLeaderVO(
                range.raw(),
                overview(actor, range),
                students,
                trends(scopes, range),
                attention(scopes),
                rankingPreview(rows, students));
    }

    private LeaderOverviewVO overview(SessionPrincipal actor, DashboardRange range) {
        List<Long> scopes = actor.managedDirectionIds();
        long active = dashboard.countActiveStudents(scopes);
        long daily = dashboard.countDailySubmitted(scopes, utcStart(range), utcEndExclusive(range));
        long weekly = dashboard.countWeeklySubmitted(scopes, utcStart(range), utcEndExclusive(range));
        long weekBuckets = Math.max(1, (range.days() + 6) / 7);
        return new LeaderOverviewVO(
                active,
                dashboard.countAllStudents(scopes),
                dashboard.countTodayDaily(scopes, range.toInclusive()),
                rate(daily, active * range.days()),
                rate(weekly, active * weekBuckets),
                dashboard.countPendingAi(scopes),
                dashboard.countFailedAi(scopes),
                dashboard.countPendingReview(scopes),
                dashboard.countPendingOj(scopes),
                dashboard.sumPointsAdded(scopes, utcStart(range), utcEndExclusive(range)));
    }

    /** 明细行已带积分并按积分降序返回：同分并列与前一条同名次，否则名次 = 行号 + 1。 */
    private List<LeaderStudentVO> withDirectionRanks(List<LeaderStudentRow> rows) {
        List<LeaderStudentVO> sorted = new ArrayList<>();
        for (LeaderStudentRow row : rows) {
            sorted.add(new LeaderStudentVO(
                    String.valueOf(row.id()),
                    row.name(),
                    row.membershipStatus(),
                    TimeFormat.toOffset(row.lastDailyAt()),
                    TimeFormat.toOffset(row.lastWeeklyAt()),
                    row.points().intValue(),
                    null));
        }
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0 && sorted.get(i).points() == sorted.get(i - 1).points()) {
                sorted.set(i, withRank(sorted.get(i), sorted.get(i - 1).directionRank()));
            } else {
                sorted.set(i, withRank(sorted.get(i), i + 1));
            }
        }
        return sorted;
    }

    private LeaderStudentVO withRank(LeaderStudentVO vo, Integer rank) {
        return new LeaderStudentVO(
                vo.memberId(), vo.displayName(), vo.membershipStatus(), vo.lastDailyAt(), vo.lastWeeklyAt(),
                vo.points(), rank);
    }

    private List<DashboardTrendVO> trends(List<Long> scopes, DashboardRange range) {
        Map<LocalDate, TrendRow> byDay = new java.util.LinkedHashMap<>();
        for (TrendRow row : dashboard.selectTrends(scopes, utcStart(range), utcEndExclusive(range))) {
            byDay.put(row.businessDay(), row);
        }
        var result = new ArrayList<DashboardTrendVO>();
        for (LocalDate day = range.fromInclusive(); !day.isAfter(range.toInclusive()); day = day.plusDays(1)) {
            TrendRow source = byDay.get(day);
            result.add(new DashboardTrendVO(
                    day.toString(),
                    source == null ? 0 : source.dailySubmitted().intValue(),
                    source == null ? 0 : source.dailyScored().intValue(),
                    source == null ? 0 : source.pointsAdded().intValue()));
        }
        return result;
    }

    private List<DashboardAttentionVO> attention(List<Long> scopes) {
        List<DashboardAttentionVO> items = new ArrayList<>();
        items.addAll(toAttention(dashboard.selectAttentionFailed(scopes), "SCORING_FAILED"));
        items.addAll(toAttention(dashboard.selectAttentionPendingReview(scopes), "PENDING_REVIEW"));
        items.addAll(toAttention(dashboard.selectAttentionPendingOj(scopes), "PENDING_OJ"));
        items.sort(Comparator.comparingInt(DashboardLeaderServiceImpl::priority));
        return items.size() <= 10 ? items : new ArrayList<>(items.subList(0, 10));
    }

    private List<DashboardAttentionVO> toAttention(List<AttentionRow> rows, String type) {
        List<DashboardAttentionVO> result = new ArrayList<>();
        for (AttentionRow row : rows) {
            result.add(new DashboardAttentionVO(
                    type,
                    String.valueOf(row.memberId()),
                    row.displayName(),
                    row.directionName(),
                    TimeFormat.toOffset(row.occurredAt()),
                    row.status()));
        }
        return result;
    }

    /** 排行预览：明细行与 VO 同序，方向信息已在 SQL 里带出，不再逐条回查方向表。 */
    private List<LeaderRankingPreviewVO> rankingPreview(List<LeaderStudentRow> rows, List<LeaderStudentVO> students) {
        List<LeaderRankingPreviewVO> preview = new ArrayList<>();
        int limit = Math.min(10, rows.size());
        for (int i = 0; i < limit; i++) {
            LeaderStudentRow row = rows.get(i);
            LeaderStudentVO student = students.get(i);
            preview.add(new LeaderRankingPreviewVO(
                    student.memberId(),
                    student.displayName(),
                    String.valueOf(row.directionId()),
                    row.directionName(),
                    student.points(),
                    student.directionRank()));
        }
        return preview;
    }

    private static int priority(DashboardAttentionVO item) {
        return switch (item.type()) {
            case "SCORING_FAILED" -> 1;
            case "PENDING_REVIEW" -> 2;
            case "PENDING_OJ" -> 3;
            default -> 4;
        };
    }
}
