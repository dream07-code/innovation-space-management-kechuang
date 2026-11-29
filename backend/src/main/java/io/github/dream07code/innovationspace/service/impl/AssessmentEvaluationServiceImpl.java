package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.entity.AssessmentResult;
import io.github.dream07code.innovationspace.entity.AssessmentReviewEntity;
import io.github.dream07code.innovationspace.entity.OjJudgeResultEntity;
import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.judge.OjVerdict;
import io.github.dream07code.innovationspace.mapper.AssessmentItemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentResultMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentReviewEntityMapper;
import io.github.dream07code.innovationspace.mapper.OjJudgeResultEntityMapper;
import io.github.dream07code.innovationspace.service.AssessmentEvaluationService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * OJ 考核计分实现。
 *
 * <p>不再调用任何 AI 模型：自动分直接按通过的测试点比例计算
 * （{@code round(通过数 / 总数 * 100)}），人工评分可随时覆盖自动分。
 *
 * <p>判题内部错误或没有测试点时不给自动分，结果置为「待复核」，由人工决定分数。
 */
@Service
public class AssessmentEvaluationServiceImpl implements AssessmentEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(AssessmentEvaluationServiceImpl.class);

    private final AssessmentResultMapper results;
    private final AssessmentReviewEntityMapper reviews;
    private final OjJudgeResultEntityMapper judgeResults;
    private final AssessmentItemMapper items;
    private final Clock clock;

    public AssessmentEvaluationServiceImpl(
            AssessmentResultMapper results,
            AssessmentReviewEntityMapper reviews,
            OjJudgeResultEntityMapper judgeResults,
            AssessmentItemMapper items,
            Clock clock) {
        this.results = results;
        this.reviews = reviews;
        this.judgeResults = judgeResults;
        this.items = items;
        this.clock = clock;
    }

    /** 判题完成后重算成绩；不再有 AI 评分环节。 */
    @Override
    public synchronized void evaluateAfterJudge(long submissionId) {
        refreshResult(submissionId);
    }

    @Override
    public synchronized void refreshResult(long submissionId) {
        var judge = judge(submissionId);
        if (judge == null) {
            return;
        }

        var review =
                reviews.selectList(
                        Wrappers.<AssessmentReviewEntity>lambdaQuery()
                                .select(AssessmentReviewEntity::getScore)
                                .eq(AssessmentReviewEntity::getSubmissionId, submissionId)
                                .eq(AssessmentReviewEntity::getStatus, "ACTIVE")
                                .orderByDesc(AssessmentReviewEntity::getVersion)
                                .last("LIMIT 1"));
        Integer humanScore = review.isEmpty() ? null : review.getFirst().getScore();
        Integer autoScore = autoScore(judge);
        int itemScore = itemScoreOf(submissionId);

        String scoreSource;
        String resultStatus;
        Integer finalScore;
        if (humanScore != null) {
            scoreSource = "HUMAN";
            resultStatus = "COMPLETE";
            finalScore = scale(itemScore, humanScore);
        } else if (autoScore != null) {
            scoreSource = "AUTO";
            resultStatus = "COMPLETE";
            finalScore = scale(itemScore, autoScore);
        } else {
            scoreSource = "PENDING";
            resultStatus = "NEEDS_REVIEW";
            finalScore = null;
        }

        LocalDateTime now = nowUtc();
        int updated =
                results.refreshResultRow(
                        submissionId,
                        judge.verdict().name(),
                        judge.passedTestCases(),
                        judge.totalTestCases(),
                        judge.timeMs(),
                        judge.memoryKb(),
                        autoScore,
                        humanScore,
                        finalScore,
                        scoreSource,
                        resultStatus,
                        now);
        if (updated == 0) {
            var row = new AssessmentResult();
            row.setSubmissionId(submissionId);
            row.setTechnicalVerdict(judge.verdict().name());
            row.setPassedTestCases(judge.passedTestCases());
            row.setTotalTestCases(judge.totalTestCases());
            row.setTimeMs(judge.timeMs());
            row.setMemoryKb(judge.memoryKb());
            row.setAutoScore(autoScore);
            row.setHumanScore(humanScore);
            row.setFinalScore(finalScore);
            row.setScoreSource(scoreSource);
            row.setResultStatus(resultStatus);
            row.setPublishedAt(now);
            row.setUpdatedAt(now);
            results.insert(row);
        }
        if (autoScore == null) {
            log.warn(
                    "Submission {} has no automatic score (verdict={}, cases={}/{}), waiting for manual review",
                    submissionId,
                    judge.verdict(),
                    judge.passedTestCases(),
                    judge.totalTestCases());
        }
    }

    /**
     * 按通过的测试点计算自动分（0-100）。
     *
     * <p>判题内部错误或没有测试点时不自动给分：这类失败可能是判题环节问题，
     * 直接给 0 分会误伤成员，因此返回 null 交由人工复核。
     */
    public static Integer autoScore(OjJudgeResult judge) {
        if (judge.verdict() == OjVerdict.INTERNAL_ERROR || judge.totalTestCases() <= 0) {
            return null;
        }
        int passed = Math.max(0, Math.min(judge.passedTestCases(), judge.totalTestCases()));
        return (int) Math.round(passed * 100.0 / judge.totalTestCases());
    }

    /**
     * 分值口径换算：final = round(条目分值 × 百分比 / 100)。四舍五入与 autoScore 一致；
     * 条目分值 100（迁移回填值）时结果与旧百分数逐例相等。无百分比（待人工）时为 null。
     */
    public static Integer scale(int itemScore, Integer ratioPercent) {
        if (ratioPercent == null) {
            return null;
        }
        return (int) Math.round(itemScore * ratioPercent / 100.0);
    }

    /** 该提交对应考核条目的分值；条目缺失时按 100 兜底（旧口径防扒）。 */
    private int itemScoreOf(long submissionId) {
        List<Integer> scores = results.selectProgramItemScores(submissionId);
        return scores.isEmpty() ? 100 : scores.getFirst();
    }

    private OjJudgeResult judge(long submissionId) {
        var row =
                judgeResults.selectOne(
                        Wrappers.<OjJudgeResultEntity>lambdaQuery()
                                .eq(OjJudgeResultEntity::getSubmissionId, submissionId));
        if (row == null) {
            return null;
        }
        return new OjJudgeResult(
                OjVerdict.valueOf(row.getVerdict()),
                row.getPassedTestCases(),
                row.getTotalTestCases(),
                row.getTimeMs(),
                row.getMemoryKb(),
                row.getSafeError());
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
