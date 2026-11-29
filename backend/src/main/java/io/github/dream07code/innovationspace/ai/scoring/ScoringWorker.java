package io.github.dream07code.innovationspace.ai.scoring;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.config.properties.PointsPolicyProperties;
import io.github.dream07code.innovationspace.config.properties.ScoringProperties;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.entity.Report;
import io.github.dream07code.innovationspace.entity.ReportScoringTask;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.ReportMapper;
import io.github.dream07code.innovationspace.mapper.ReportScoringTaskMapper;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 评分 worker：从 report_scoring_task 队列取任务、调评分模型、结算积分并落任务状态。
 *
 * <p>领取走 CAS（status=旧值 才能置 PROCESSING），执行内先锁成员与任务行再校验
 * 「仍是当前版本 + 会员资格仍符合」，任何失败按指数退避转 RETRYING / REVIEW_REQUIRED，
 * 租约过期的 PROCESSING 由 recoverExpiredLeases 回收。口径与旧 JdbcTemplate 实现逐字一致。
 */
@Service
public class ScoringWorker {
    private record TaskContext(long taskId, long reportId, long versionId, long memberId) {}

    private final ReportScoringTaskMapper tasks;
    private final ReportMapper reports;
    private final MemberMapper members;
    private final ScoringProviderRegistry registry;
    private final PointLedgerService points;
    private final ScoringProperties properties;
    private final PointsPolicyProperties pointsPolicy;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ScoringWorker(
            ReportScoringTaskMapper tasks,
            ReportMapper reports,
            MemberMapper members,
            ScoringProviderRegistry registry,
            PointLedgerService points,
            ScoringProperties properties,
            PointsPolicyProperties pointsPolicy,
            Clock clock,
            PlatformTransactionManager manager) {
        this.tasks = tasks;
        this.reports = reports;
        this.members = members;
        this.registry = registry;
        this.points = points;
        this.properties = properties;
        this.pointsPolicy = pointsPolicy;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    public boolean processOne() {
        recoverExpiredLeases();
        LocalDateTime now = nowUtc();
        var claimable =
                tasks.selectList(
                        Wrappers.<ReportScoringTask>lambdaQuery()
                                .in(ReportScoringTask::getStatus, "QUEUED", "RETRYING")
                                .and(
                                        wrapper ->
                                                wrapper
                                                        .isNull(ReportScoringTask::getNextRetryAt)
                                                        .or()
                                                        .le(ReportScoringTask::getNextRetryAt, now))
                                .orderByAsc(ReportScoringTask::getId)
                                .last("LIMIT 1"));
        if (claimable.isEmpty()) {
            return false;
        }
        long taskId = claimable.getFirst().getId();
        String oldStatus = claimable.getFirst().getStatus();
        int changed = tasks.claimTask(taskId, oldStatus, now);
        if (changed == 0) {
            return true;
        }
        TaskContext context = context(taskId);
        if (!currentCycle(context)) {
            transition(taskId, "STALE", null, null, null);
            return true;
        }
        try {
            var score = registry.provider().score(loadInput(context));
            score.validate();
            tx.executeWithoutResult(
                    status -> {
                        lockMember(context.memberId());
                        var task = lockedTask(taskId);
                        if (!"PROCESSING".equals(task.getStatus())) {
                            return;
                        }
                        var current = tasks.selectCurrentCycleWithScore(context.versionId());
                        if (!eligible(current)) {
                            transition(taskId, "STALE", null, null, null);
                            return;
                        }
                        int currentPoints = reports.sumDeltaByReport(context.reportId());
                        int currentAiPoints =
                                points.sourceNet(context.memberId(), context.reportId(), "AI_ADJUSTMENT");
                        int delta =
                                "BASE_PLUS_AI".equals(pointsPolicy.getPointsMode())
                                        ? score.score() - currentAiPoints
                                        : score.score() - currentPoints;
                        if (currentPoints + delta > pointsPolicy.getMaxFinalScore()) {
                            throw new IllegalArgumentException("Final score exceeds configured maximum");
                        }
                        Instant effectiveAt = toInstant(current.firstSubmittedAt());
                        if (delta != 0) {
                            points.appendIfAbsent(
                                    context.memberId(),
                                    context.reportId(),
                                    context.versionId(),
                                    delta,
                                    "AI_ADJUSTMENT",
                                    "AI_SCORE:" + taskId + ":" + score.score(),
                                    effectiveAt);
                        }
                        reports.update(
                                null,
                                Wrappers.<Report>lambdaUpdate()
                                        .set(Report::getScoreStatus, "SCORED")
                                        .set(Report::getFinalScore, score.score())
                                        .set(Report::getScoreReason, score.reason())
                                        .set(Report::getRubricVersion, ScoringRubric.VERSION)
                                        .set(Report::getUpdatedAt, nowUtc())
                                        .eq(Report::getId, context.reportId()));
                        transition(
                                taskId,
                                "SCORED",
                                score.score(),
                                score.reason(),
                                score.provider() + "/" + score.model());
                    });
            return true;
        } catch (Exception error) {
            handleFailure(context, error);
            return true;
        }
    }

    private TaskContext context(long taskId) {
        var row = tasks.selectTaskContext(taskId);
        return new TaskContext(taskId, row.reportId(), row.reportVersionId(), row.memberId());
    }

    private boolean currentCycle(TaskContext context) {
        // 与旧实现一致：外层预检不带 score_status（MANUAL 检查恒过），事务内才带全字段。
        var row = tasks.selectCurrentCycle(context.versionId());
        return row != null && eligible(row);
    }

    private static boolean eligible(ReportScoringTaskMapper.CycleRow row) {
        return "ACTIVE".equals(row.membershipStatus())
                && !"MANUAL".equals(row.scoreStatus())
                && toInstant(row.firstSubmittedAt())
                        .compareTo(toInstant(row.membershipStartedAt()))
                >= 0;
    }

    private ScoringInput loadInput(TaskContext context) {
        var row = reports.selectScoringInput(context.reportId(), context.versionId());
        return new ScoringInput(
                row.reportType(),
                String.valueOf(context.versionId()),
                ScoringRubric.VERSION,
                String.valueOf(row.contentJson()));
    }

    private void handleFailure(TaskContext context, Exception error) {
        tx.executeWithoutResult(
                status -> {
                    lockMember(context.memberId());
                    var task = lockedTask(context.taskId());
                    if (!"PROCESSING".equals(task.getStatus())) {
                        return;
                    }
                    if (!currentCycle(context)) {
                        transition(context.taskId(), "STALE", null, null, null);
                        return;
                    }
                    int attempt = task.getAttempt() + 1;
                    String state = attempt > properties.getMaxRetries() ? "REVIEW_REQUIRED" : "RETRYING";
                    LocalDateTime now = nowUtc();
                    tasks.update(
                            null,
                            Wrappers.<ReportScoringTask>lambdaUpdate()
                                    .set(ReportScoringTask::getStatus, state)
                                    .set(ReportScoringTask::getAttempt, attempt)
                                    .set(ReportScoringTask::getSafeErrorCode, safeCode(error))
                                    .set(
                                            ReportScoringTask::getNextRetryAt,
                                            state.equals("RETRYING")
                                                    ? LocalDateTime.ofInstant(
                                                            clock.instant().plusSeconds((long) Math.pow(2, attempt)),
                                                            ZoneOffset.UTC)
                                                    : null)
                                    .set(
                                            ReportScoringTask::getFinishedAt,
                                            state.equals("RETRYING") ? null : now)
                                    .set(ReportScoringTask::getUpdatedAt, now)
                                    .eq(ReportScoringTask::getId, context.taskId()));
                });
    }

    private void recoverExpiredLeases() {
        Instant now = clock.instant();
        Instant cutoff =
                now.minusMillis((long) properties.getConnectTimeoutMs() + properties.getRequestTimeoutMs() + 5000L);
        tasks.recoverExpiredLeases(
                properties.getMaxRetries(), toLocal(now), toLocal(cutoff));
    }

    private void transition(long id, String state, Integer score, String reason, String metadata) {
        tasks.transitionTask(id, state, score, reason, metadata, nowUtc());
    }

    private void lockMember(long memberId) {
        members.selectOne(
                Wrappers.<Member>lambdaQuery()
                        .select(Member::getId, Member::getMembershipStatus, Member::getMembershipStartedAt)
                        .eq(Member::getId, memberId)
                        .last("FOR UPDATE"));
    }

    private ReportScoringTask lockedTask(long taskId) {
        return tasks.selectOne(
                Wrappers.<ReportScoringTask>lambdaQuery()
                        .eq(ReportScoringTask::getId, taskId)
                        .last("FOR UPDATE"));
    }

    private static String safeCode(Exception error) {
        String text = error.toString().toLowerCase(Locale.ROOT);
        if (text.contains("timeout")) return "TIMEOUT";
        if (text.contains("json") || text.contains("validation")) return "INVALID_RESPONSE";
        return "PROVIDER_ERROR";
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static LocalDateTime toLocal(Instant value) {
        return LocalDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
