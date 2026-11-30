package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.common.util.Jsons;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.config.properties.MembershipRemovalProperties;
import io.github.dream07code.innovationspace.entity.AppUser;
import io.github.dream07code.innovationspace.entity.AuditLog;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.mapper.AppUserMapper;
import io.github.dream07code.innovationspace.mapper.AuditLogMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.MembershipRemovalMapper;
import io.github.dream07code.innovationspace.mapper.MembershipRemovalMapper.ActiveMember;
import io.github.dream07code.innovationspace.mapper.MembershipRemovalMapper.Candidate;
import io.github.dream07code.innovationspace.service.MembershipRemovalService;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.innovationspace.service.support.InactivityPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
  * 成员不活跃自动移出：连续 14 个完整自然日（按 Asia/Shanghai 日界）未提交日报的学生
  * 移出并收尾（积分冲正、评分任务置 STALE、会话吊销、审计留痕）。
  *
  * <p>单个成员的移出在自己的事务里执行：removeDueMembers 通过 this 调用
  * removeDueMember（自调用），@Transactional 代理不生效，故沿用显式
  * TransactionTemplate；这也让 Mockito spy 能拦截单成员调用（批量失败隔离依赖它）。
  */
@Service
public class MembershipRemovalServiceImpl implements MembershipRemovalService {
    private static final String REMOVAL_REASON = "TWO_WEEKS_NO_DAILY_REPORT";
    private static final String REVOKE_REASON = "MEMBER_AUTO_REMOVED";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_REMOVED = "REMOVED";
    private static final String RESOURCE_TYPE_MEMBER = "MEMBER";
    private static final String ACTION_REMOVED = "MEMBER_AUTO_REMOVED";
    private static final String ACTION_REMOVAL_FAILED = "MEMBER_AUTO_REMOVAL_FAILED";

    private final MembershipRemovalMapper removalMapper;
    private final MemberMapper memberMapper;
    private final AppUserMapper appUserMapper;
    private final AuditLogMapper auditLogMapper;
    private final PointLedgerService points;
    private final InactivityPolicy policy;
    private final Clock clock;
    private final MembershipRemovalProperties properties;
    private final TransactionTemplate tx;

    public MembershipRemovalServiceImpl(
            MembershipRemovalMapper removalMapper,
            MemberMapper memberMapper,
            AppUserMapper appUserMapper,
            AuditLogMapper auditLogMapper,
            PointLedgerService points,
            InactivityPolicy policy,
            Clock clock,
            MembershipRemovalProperties properties,
            PlatformTransactionManager manager) {
        this.removalMapper = removalMapper;
        this.memberMapper = memberMapper;
        this.appUserMapper = appUserMapper;
        this.auditLogMapper = auditLogMapper;
        this.points = points;
        this.policy = policy;
        this.clock = clock;
        this.properties = properties;
        this.tx = new TransactionTemplate(manager);
    }

    @Override
    public int removeDueMembers() {
        int removed = 0;
        List<Candidate> candidates = removalMapper.selectCandidates(null, properties.getRemovalBatchSize());
        for (Candidate candidate : candidates) {
            long memberId = candidate.memberId();
            try {
                if (removeDueMember(memberId)) removed++;
            } catch (Exception failure) {
                recordFailureSafely(memberId);
            }
        }
        return removed;
    }

    @Override
    public boolean removeDueMember(long memberId) {
        // 便宜的候选预检；并发变化由锁内重查兜底。
        if (removalMapper.selectCandidates(memberId, 1).isEmpty()) return false;
        Instant now = clock.instant();
        LocalDate businessDate = LocalDate.now(clock.withZone(TimeFormat.BUSINESS_ZONE));
        Boolean removed =
                tx.execute(
                        status -> {
                            // 锁顺序：先 app_user 后 member，与补交日报路径一致，避免交叉死锁。
                            Long userId = removalMapper.selectUserIdByMemberIdForUpdate(memberId);
                            ActiveMember locked = removalMapper.selectActiveMemberForUpdate(memberId);
                            if (userId == null || locked == null) return false;
                            LocalDateTime membershipStartedUtc = locked.membershipStartedAt();
                            Instant membershipStarted = TimeFormat.toInstant(membershipStartedUtc);
                            LocalDateTime lastSubmittedUtc =
                                    removalMapper.selectLatestDailySubmittedAt(memberId, membershipStartedUtc);
                            Instant lastSubmitted = TimeFormat.toInstant(lastSubmittedUtc);
                            var evaluation =
                                    policy.evaluate(
                                            businessDate,
                                            businessDate(membershipStartedUtc),
                                            lastSubmittedUtc == null ? null : businessDate(lastSubmittedUtc));
                            if (!evaluation.removable()) return false;
                            LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
                            int changed =
                                    memberMapper.update(
                                            null,
                                            Wrappers.<Member>lambdaUpdate()
                                                    .eq(Member::getId, memberId)
                                                    .eq(Member::getMembershipStatus, STATUS_ACTIVE)
                                                    .set(Member::getMembershipStatus, STATUS_REMOVED)
                                                    .set(Member::getRemovedAt, nowUtc)
                                                    .set(Member::getRemovalReason, REMOVAL_REASON)
                                                    .setSql("version=version+1")
                                                    .set(Member::getUpdatedAt, nowUtc));
                            if (changed == 0) return false;
                            removalMapper.markScoringTasksStale(memberId, nowUtc, nowUtc);
                            points.reverseNonZeroEntries(memberId, InactivityPolicy.RULE_VERSION, now);
                            appUserMapper.update(
                                    null,
                                    Wrappers.<AppUser>lambdaUpdate()
                                            .eq(AppUser::getId, userId)
                                            .setSql("auth_revision=auth_revision+1"));
                            removalMapper.revokeAuthSessions(userId, nowUtc, REVOKE_REASON);
                            insertRemovalAudit(memberId, membershipStarted, lastSubmitted, evaluation);
                            return true;
                        });
        return Boolean.TRUE.equals(removed);
    }

    /** MEMBER_AUTO_REMOVED 的 detail 结构，字段顺序与旧 JSON_OBJECT 一致。 */
    private record RemovalAuditDetail(
            String reasonCode,
            String membershipStartedAt,
            String lastDailySubmittedAt,
            int completedInactiveDays,
            int thresholdDays,
            String ruleVersion) {}

    private record RemovalFailureDetail(String reasonCode) {}

    private void insertRemovalAudit(
            long memberId,
            Instant membershipStarted,
            Instant lastSubmitted,
            InactivityPolicy.Evaluation evaluation) {
        AuditLog entry = new AuditLog();
        entry.setAction(ACTION_REMOVED);
        entry.setResourceType(RESOURCE_TYPE_MEMBER);
        entry.setResourceId(memberId);
        entry.setReason(REMOVAL_REASON);
        entry.setSummary("Removed inactive student");
        entry.setResult("SUCCESS");
        entry.setDetail(
                Jsons.toJson(
                        new RemovalAuditDetail(
                                REMOVAL_REASON,
                                iso(membershipStarted),
                                lastSubmitted == null ? null : iso(lastSubmitted),
                                evaluation.completedInactiveDays(),
                                InactivityPolicy.THRESHOLD_DAYS,
                                InactivityPolicy.RULE_VERSION)));
        entry.setOccurredAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        auditLogMapper.insert(entry);
    }

    private void recordFailureSafely(long memberId) {
        try {
            AuditLog entry = new AuditLog();
            entry.setAction(ACTION_REMOVAL_FAILED);
            entry.setResourceType(RESOURCE_TYPE_MEMBER);
            entry.setResourceId(memberId);
            entry.setReason(ACTION_REMOVAL_FAILED);
            entry.setSummary("Skipped one member after failure");
            entry.setResult("FAILURE");
            entry.setDetail(Jsons.toJson(new RemovalFailureDetail(ACTION_REMOVAL_FAILED)));
            entry.setOccurredAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
            auditLogMapper.insert(entry);
        } catch (Exception ignored) {
            // 数据库级故障保持可重试：下一轮调度继续。
        }
    }

    /** 库内 UTC 时间 → 业务时区自然日，与 InactivityPolicy 的日界口径一致。 */
    private static LocalDate businessDate(LocalDateTime utc) {
        return utc.toInstant(ZoneOffset.UTC).atZone(TimeFormat.BUSINESS_ZONE).toLocalDate();
    }

    private static String iso(Instant value) {
        return DateTimeFormatter.ISO_INSTANT.format(value);
    }
}
