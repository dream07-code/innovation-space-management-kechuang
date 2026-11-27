package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.dto.MonthFilter;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.PointLedgerMapper;
import io.github.dream07code.innovationspace.mapper.RankingMapper;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.RankingService;
import io.github.dream07code.innovationspace.vo.MyRankingVO;
import io.github.dream07code.innovationspace.vo.RankingPageVO;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;

/**
 * 排行榜。榜单口径（去重、月度窗口、ACTIVE 学生）都在 RankingMapper 的 SQL 里；
 * 这里做分页参数校验、「我的排名」的名次与上榜判断。
 */
@Service
public class RankingServiceImpl implements RankingService {

    private final RankingMapper rankings;
    private final PointLedgerMapper ledger;
    private final MemberMapper members;
    private final Clock clock;

    public RankingServiceImpl(RankingMapper rankings, PointLedgerMapper ledger, MemberMapper members, Clock clock) {
        this.rankings = rankings;
        this.ledger = ledger;
        this.members = members;
        this.clock = clock;
    }

    @Override
    public RankingPageVO overall(int page, int size, String period, String month) {
        return page(page, size, null, period, month);
    }

    @Override
    public RankingPageVO byDirection(long directionId, int page, int size, String period, String month) {
        return page(page, size, directionId, period, month);
    }

    @Override
    public MyRankingVO myRanking(SessionPrincipal principal, String period, String month) {
        if (!"STUDENT".equals(principal.role()) || principal.memberId() == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
        Window window = window(period, month);
        Member member = members.selectById(principal.memberId());
        if (member == null) {
            throw ApiException.notFound();
        }
        long points = window.month() == null
                ? ledger.sumDelta(principal.memberId(), null, null)
                : ledger.sumDelta(principal.memberId(), utc(window.fromUtc()), utc(window.toUtc()));
        boolean eligible = "ACTIVE".equals(member.getMembershipStatus());
        long directionId = member.getDirectionId();
        // 月度榜的集合只含「当月有积分流水」的人（哪怕净额为 0），没流水的人压根不在
        // 集合里：名次必须是 null，不能按「比我高的人数+1」算，否则会出现「4 / 3」
        // 这种名次大于总人数的结果。
        boolean onBoard = window.month() == null || hasEntriesIn(principal.memberId(), window);
        Long overallRank = eligible && onBoard ? rankOf(points, null, window) : null;
        Long directionRank = eligible && onBoard ? rankOf(points, directionId, window) : null;
        LocalDateTime fromUtc = utcOrNull(window.fromUtc());
        LocalDateTime toUtc = utcOrNull(window.toUtc());
        return new MyRankingVO(
                String.valueOf(member.getId()),
                String.valueOf(directionId),
                window.name(),
                window.month(),
                points,
                overallRank,
                directionRank,
                (int) rankings.countRanked(null, fromUtc, toUtc),
                (int) rankings.countRanked(directionId, fromUtc, toUtc),
                eligible,
                TimeFormat.toOffset(nowUtc()));
    }

    private RankingPageVO page(int page, int size, Long directionId, String period, String month) {
        if (page < 1 || size < 1 || size > 200) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST);
        }
        Window window = window(period, month);
        Page<io.github.dream07code.innovationspace.vo.RankingEntryVO> result = rankings.selectRankingPage(
                Page.of(page, size), directionId, utcOrNull(window.fromUtc()), utcOrNull(window.toUtc()));
        return new RankingPageVO(
                result.getRecords(),
                page,
                size,
                (int) result.getTotal(),
                window.name(),
                window.month(),
                TimeFormat.toOffset(nowUtc()));
    }

    private long rankOf(long points, Long directionId, Window window) {
        return rankings.countAbove(points, directionId, utcOrNull(window.fromUtc()), utcOrNull(window.toUtc())) + 1;
    }

    /** 该成员在统计窗口内是否有积分流水（哪怕净额为 0）——名次和总人数用同一个集合。 */
    private boolean hasEntriesIn(long memberId, Window window) {
        Long rows = ledger.selectCount(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<io.github.dream07code.innovationspace.entity.PointLedger>lambdaQuery()
                        .eq(io.github.dream07code.innovationspace.entity.PointLedger::getMemberId, memberId)
                        .ge(io.github.dream07code.innovationspace.entity.PointLedger::getBusinessEffectiveAt, utc(window.fromUtc()))
                        .lt(io.github.dream07code.innovationspace.entity.PointLedger::getBusinessEffectiveAt, utc(window.toUtc())));
        return rows != null && rows > 0;
    }

    private record Window(String name, String month, Instant fromUtc, Instant toUtc) {}

    private Window window(String value, String month) {
        String normalized = value == null || value.isBlank() ? "ALL_TIME" : value;
        if (!"ALL_TIME".equals(normalized) && !"MONTH".equals(normalized)) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST);
        }
        if ("ALL_TIME".equals(normalized)) {
            if (month != null && !month.isBlank()) {
                throw new ApiException(400, ErrorCode.INVALID_REQUEST);
            }
            return new Window("ALL_TIME", null, null, null);
        }
        if (month == null || month.isBlank()) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST);
        }
        MonthFilter filter = MonthFilter.parse(month, clock);
        return new Window("MONTH", filter.sqlMonth(), filter.startUtc(), filter.endUtc());
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static LocalDateTime utcOrNull(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
