package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.dto.MonthFilter;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.entity.PointLedger;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.PointLedgerMapper;
import io.github.dream07code.innovationspace.mapper.PointLedgerMapper.LedgerRow;
import io.github.dream07code.innovationspace.mapper.PointLedgerMapper.ReversalCandidate;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.innovationspace.vo.PointEntryVO;
import io.github.dream07code.innovationspace.vo.PointsSummaryVO;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 积分流水。写路径（appendIfAbsent/reverse）幂等键唯一，重复入账按已入账处理；
 * 流水来源决定展示文案（reason 不落库，读时翻译）。
 */
@Service
public class PointLedgerServiceImpl implements PointLedgerService {

    private static final String RULE_VERSION_V1 = "v1";
    private static final String REVERSAL_KEY_PREFIX = "MEMBERSHIP_POINTS_RESET:";

    private final PointLedgerMapper ledger;
    private final MemberMapper members;
    private final Clock clock;

    public PointLedgerServiceImpl(PointLedgerMapper ledger, MemberMapper members, Clock clock) {
        this.ledger = ledger;
        this.members = members;
        this.clock = clock;
    }

    @Override
    public long total(long memberId) {
        return ledger.sumDelta(memberId, null, null);
    }

    @Override
    public long total(long memberId, MonthFilter month) {
        return ledger.sumDelta(memberId, utc(month.startUtc()), utc(month.endUtc()));
    }

    @Override
    public PointsSummaryVO summary(long memberId, String monthValue) {
        MonthFilter month = MonthFilter.parse(monthValue, clock);
        return new PointsSummaryVO(
                String.valueOf(memberId),
                total(memberId),
                month.sqlMonth(),
                total(memberId, month),
                TimeFormat.toOffset(nowUtc()));
    }

    @Override
    public PageResult<PointEntryVO> ledger(
            SessionPrincipal principal, Long requestedMember, String monthValue, int page, int size) {
        validatePage(page, size);
        long memberId = resolveMember(principal, requestedMember);
        MonthFilter month = monthValue == null || monthValue.isBlank() ? null : MonthFilter.parse(monthValue, clock);
        Page<LedgerRow> result = ledger.selectLedgerPage(
                Page.of(page, size),
                memberId,
                month == null ? null : utc(month.startUtc()),
                month == null ? null : utc(month.endUtc()));
        List<PointEntryVO> items = result.getRecords().stream().map(this::toEntry).toList();
        return PageResult.of(items, page, size, result.getTotal());
    }

    @Override
    public void appendIfAbsent(
            long memberId, long reportId, long reportVersionId, int delta, String source, String eventKey,
            Instant effectiveAt) {
        requireEventKey(eventKey);
        insertQuietly(buildEntry(memberId, delta, source, effectiveAt, reportId, reportVersionId), eventKey);
    }

    @Override
    public void appendIfAbsent(long memberId, int delta, String source, String eventKey, Instant effectiveAt) {
        requireEventKey(eventKey);
        insertQuietly(buildEntry(memberId, delta, source, effectiveAt, null, null), eventKey);
    }

    @Override
    public int reverseNonZeroEntries(long memberId, String ruleVersion, Instant recordedAt) {
        requireRuleVersion(ruleVersion);
        List<ReversalCandidate> candidates = ledger.selectReversalCandidates(memberId);
        int inserted = 0;
        for (ReversalCandidate candidate : candidates) {
            String eventKey = REVERSAL_KEY_PREFIX + memberId + ":" + candidate.id() + ":" + ruleVersion;
            PointLedger reversal = new PointLedger();
            reversal.setMemberId(memberId);
            reversal.setReportId(candidate.reportId());
            reversal.setReportVersionId(candidate.reportVersionId());
            reversal.setDelta(-candidate.delta());
            reversal.setSource("REVERSAL");
            reversal.setBusinessEffectiveAt(candidate.businessEffectiveAt());
            reversal.setRecordedAt(utc(recordedAt));
            reversal.setRuleVersion(ruleVersion);
            reversal.setEventKey(eventKey);
            try {
                ledger.insert(reversal);
                inserted++;
            } catch (DuplicateKeyException duplicate) {
                // 之前的移出/恢复已经冲正过这条原始流水：幂等键是事实来源，跳过即可。
            }
        }
        return inserted;
    }

    @Override
    public int sourceNet(long memberId, String source) {
        return sourceNet(memberId, null, source);
    }

    @Override
    public int sourceNet(long memberId, Long reportId, String source) {
        List<PointLedger> entries = ledger.selectList(Wrappers.<PointLedger>lambdaQuery()
                .eq(PointLedger::getMemberId, memberId));
        // REVERSAL 行按 event_key 里记录的原始流水 id 归属到原来源，避免冲正行被算错口径。
        Map<Long, String> originalSources = new HashMap<>();
        for (PointLedger entry : entries) {
            if (!"REVERSAL".equals(entry.getSource())) {
                originalSources.put(entry.getId(), entry.getSource());
            }
        }
        int net = 0;
        for (PointLedger entry : entries) {
            if (reportId != null && !reportId.equals(entry.getReportId())) {
                continue;
            }
            boolean counted = source.equals(entry.getSource());
            if ("REVERSAL".equals(entry.getSource())) {
                String[] parts = String.valueOf(entry.getEventKey()).split(":");
                if (parts.length >= 3) {
                    try {
                        counted = source.equals(originalSources.get(Long.parseLong(parts[2])));
                    } catch (NumberFormatException ignored) {
                        counted = false;
                    }
                }
            }
            if (counted) {
                net += entry.getDelta();
            }
        }
        return net;
    }

    /** 学生查看自己、管理员看任意人、负责人看所辖方向；其余一律 403。 */
    private long resolveMember(SessionPrincipal principal, Long requested) {
        if (requested == null) {
            if (principal.memberId() == null) {
                throw new ApiException(400, ErrorCode.INVALID_REQUEST);
            }
            return principal.memberId();
        }
        if (principal.memberId() != null && Objects.equals(principal.memberId(), requested)) {
            return requested;
        }
        if ("COLLEGE_ADMIN".equals(principal.role())) {
            return requested;
        }
        if ("DIRECTION_LEADER".equals(principal.role())) {
            if (principal.managedDirectionIds().isEmpty()) {
                throw new ApiException(403, ErrorCode.FORBIDDEN);
            }
            Member member = members.selectById(requested);
            if (member != null && principal.managedDirectionIds().contains(member.getDirectionId())) {
                return requested;
            }
        }
        throw new ApiException(403, ErrorCode.FORBIDDEN);
    }

    private PointEntryVO toEntry(LedgerRow row) {
        return new PointEntryVO(
                String.valueOf(row.id()),
                String.valueOf(row.memberId()),
                row.reportType(),
                row.reportId() == null ? null : String.valueOf(row.reportId()),
                row.reportVersion(),
                row.delta(),
                row.source(),
                reason(row.source()),
                TimeFormat.toOffset(row.businessEffectiveAt()),
                TimeFormat.toOffset(row.recordedAt()),
                row.ruleVersion());
    }

    private String reason(String source) {
        return switch (source) {
            case "SUBMISSION_BASE" -> "报告正式提交保底积分";
            case "AI_ADJUSTMENT" -> "报告评分调整";
            case "MANUAL_ADJUSTMENT" -> "人工积分调整";
            case "REVERSAL" -> "积分冲正";
            case "ASSESSMENT_REWARD" -> "考核奖励";
            default -> "积分流水";
        };
    }

    private PointLedger buildEntry(
            long memberId, int delta, String source, Instant effectiveAt, Long reportId, Long reportVersionId) {
        PointLedger entry = new PointLedger();
        entry.setMemberId(memberId);
        entry.setReportId(reportId);
        entry.setReportVersionId(reportVersionId);
        entry.setDelta(delta);
        entry.setSource(source);
        entry.setBusinessEffectiveAt(utc(effectiveAt));
        entry.setRecordedAt(nowUtc());
        entry.setRuleVersion(RULE_VERSION_V1);
        return entry;
    }

    private void insertQuietly(PointLedger entry, String eventKey) {
        entry.setEventKey(eventKey);
        try {
            ledger.insert(entry);
        } catch (DuplicateKeyException duplicate) {
            // 并发 worker 可能同时处理同一版本；唯一 eventKey 是事实来源，重复入账直接忽略。
        }
    }

    private static void requireEventKey(String eventKey) {
        if (eventKey == null || eventKey.isBlank()) {
            throw new IllegalArgumentException("eventKey");
        }
    }

    private static void requireRuleVersion(String ruleVersion) {
        if (ruleVersion == null || ruleVersion.isBlank() || ruleVersion.length() > 64) {
            throw new IllegalArgumentException("ruleVersion");
        }
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 200) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST);
        }
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private LocalDateTime nowUtc() {
        return utc(clock.instant());
    }
}
