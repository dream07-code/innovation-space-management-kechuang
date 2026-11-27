package io.github.dream07code.innovationspace.service.impl;

import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.rate;
import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.utcEndExclusive;
import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.utcStart;

import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.dto.DashboardRange;
import io.github.dream07code.innovationspace.mapper.AdminDashboardMapper;
import io.github.dream07code.innovationspace.mapper.AdminDashboardMapper.AttentionRow;
import io.github.dream07code.innovationspace.mapper.AdminDashboardMapper.DirectionStatRow;
import io.github.dream07code.innovationspace.mapper.AdminDashboardMapper.TrendRow;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.DashboardAdminService;
import io.github.dream07code.innovationspace.service.support.MemberScopePolicy;
import io.github.dream07code.innovationspace.vo.AdminOverviewVO;
import io.github.dream07code.innovationspace.vo.DashboardActivityVO;
import io.github.dream07code.innovationspace.vo.DashboardAdminVO;
import io.github.dream07code.innovationspace.vo.DashboardAttentionVO;
import io.github.dream07code.innovationspace.vo.DashboardTrendVO;
import io.github.dream07code.innovationspace.vo.DirectionStatVO;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 管理员看板：只读聚合，口径（学生构成、完成率分母、待办三线）都在 Mapper 的 SQL 里；
 * 这里做权限、窗口解析与视图组装（趋势按日补零、待关注按类型定优先级）。
 */
@Service
public class DashboardAdminServiceImpl implements DashboardAdminService {

    private final AdminDashboardMapper dashboard;
    private final Clock clock;

    public DashboardAdminServiceImpl(AdminDashboardMapper dashboard, Clock clock) {
        this.dashboard = dashboard;
        this.clock = clock;
    }

    @Override
    public DashboardAdminVO summary(SessionPrincipal actor, String rangeValue) {
        MemberScopePolicy.admin(actor);
        DashboardRange range = DashboardRange.parse(rangeValue, DashboardRange.lastDays("30d", clock));
        return new DashboardAdminVO(
                range.raw(),
                overview(range),
                trends(range),
                directions(range),
                attention(range),
                recentActivity());
    }

    private AdminOverviewVO overview(DashboardRange range) {
        var counts = dashboard.selectOverviewCounts();
        long active = counts.activeStudents();
        long daily = dashboard.countDailySubmitted(utcStart(range), utcEndExclusive(range));
        long weekly = dashboard.countWeeklySubmitted(utcStart(range), utcEndExclusive(range));
        long today = dashboard.countTodayDaily(range.toInclusive());
        long weekBuckets = Math.max(1, (range.days() + 6) / 7);
        return new AdminOverviewVO(
                active,
                counts.totalStudents(),
                counts.directionLeaders(),
                counts.removedStudents(),
                today,
                rate(daily, active * range.days()),
                rate(weekly, active * weekBuckets),
                dashboard.countPendingAi(),
                dashboard.countFailedAi(),
                dashboard.countPendingReview(),
                dashboard.countPendingOj());
    }

    /** 趋势按日补零：聚合查询只返回有数据的日子，日历上每一天都要有条目。 */
    private List<DashboardTrendVO> trends(DashboardRange range) {
        Map<LocalDate, TrendRow> byDay = new LinkedHashMap<>();
        for (TrendRow row : dashboard.selectTrends(utcStart(range), utcEndExclusive(range))) {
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

    private List<DirectionStatVO> directions(DashboardRange range) {
        long weekBuckets = Math.max(1, (range.days() + 6) / 7);
        List<DirectionStatVO> result = new ArrayList<>();
        for (DirectionStatRow row : dashboard.selectDirectionStats(utcStart(range), utcEndExclusive(range))) {
            long active = row.activeStudents();
            int pending = row.failedAi().intValue() + row.pendingReview().intValue() + row.pendingOj().intValue();
            result.add(new DirectionStatVO(
                    String.valueOf(row.id()),
                    row.name(),
                    active,
                    rate(row.dailySubmitted(), active * range.days()),
                    rate(row.weeklySubmitted(), active * weekBuckets),
                    active == 0 ? 0D : Math.round(row.pointsTotal() * 100D / active) / 100D,
                    pending));
        }
        return result;
    }

    /** 待关注：四路各取前 10，按类型优先级（失败 > 复核 > 判题 > 流失风险）排序后再取 10。 */
    private List<DashboardAttentionVO> attention(DashboardRange range) {
        List<DashboardAttentionVO> items = new ArrayList<>();
        items.addAll(toAttention(dashboard.selectAttentionFailed(), "SCORING_FAILED"));
        items.addAll(toAttention(dashboard.selectAttentionPendingReview(), "PENDING_REVIEW"));
        items.addAll(toAttention(dashboard.selectAttentionPendingOj(), "PENDING_OJ"));
        items.addAll(toAttention(dashboard.selectAttentionInactivity(range.toInclusive()), "INACTIVITY_RISK"));
        items.sort(Comparator.comparingInt(DashboardAdminServiceImpl::priority));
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

    private static int priority(DashboardAttentionVO item) {
        return switch (item.type()) {
            case "SCORING_FAILED" -> 1;
            case "PENDING_REVIEW" -> 2;
            case "PENDING_OJ" -> 3;
            default -> 4;
        };
    }

    /** 近期动态：两路各取前 10，按时间倒序合并后取 10。 */
    private List<DashboardActivityVO> recentActivity() {
        List<DashboardActivityVO> items = new ArrayList<>();
        for (var row : dashboard.selectRecentAudit()) {
            items.add(new DashboardActivityVO("AUDIT", TimeFormat.toOffset(row.occurredAt()), row.summary()));
        }
        for (var row : dashboard.selectRecentAssessmentAudit()) {
            items.add(new DashboardActivityVO("ASSESSMENT_AUDIT", TimeFormat.toOffset(row.occurredAt()), row.summary()));
        }
        items.sort(Comparator.comparing(DashboardActivityVO::occurredAt).reversed());
        return items.size() <= 10 ? items : new ArrayList<>(items.subList(0, 10));
    }
}
