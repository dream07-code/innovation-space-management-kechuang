package io.github.dream07code.innovationspace.service.impl;

import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentResultMapper;
import io.github.dream07code.innovationspace.service.AssessmentPointsRewardService;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * 积分奖励结算：delta = round(20 × 本人总分 / 全场最高分)。
 *
 * 口径与结果页 totalScore 一致（每人最新一次提交的 final_score 之和 + 答题卡
 * total_score）；并列第一名同分自然并列，最高分为 0 整场不发。发放对象与排行
 * 榜资格一致：考核方向的 ACTIVE 学生。eventKey 绑定考核与成员保证幂等。
 */
@Service
public class AssessmentPointsRewardServiceImpl implements AssessmentPointsRewardService {
    private static final int TOP_REWARD = 20;

    private final AssessmentMapper assessments;
    private final AssessmentResultMapper results;
    private final PointLedgerService points;
    private final Clock clock;

    public AssessmentPointsRewardServiceImpl(
            AssessmentMapper assessments,
            AssessmentResultMapper results,
            PointLedgerService points,
            Clock clock) {
        this.assessments = assessments;
        this.results = results;
        this.points = points;
        this.clock = clock;
    }

    @Override
    public void settle(long assessmentId) {
        var assessment = assessments.selectById(assessmentId);
        if (assessment == null) {
            // 结算在 close 事务内调用，考核必然存在；无行时按运行时错误上抛（旧实现同样）。
            throw new IllegalStateException("assessment missing: " + assessmentId);
        }
        if (!Boolean.TRUE.equals(assessment.getPointsEnabled())) {
            return;
        }
        Long directionId = assessment.getDirectionId();
        if (directionId == null) {
            return;
        }

        var rows = results.selectMemberTotals(assessmentId, directionId);
        if (rows.isEmpty()) {
            return;
        }

        long topScore = 0;
        for (var row : rows) {
            topScore = Math.max(topScore, row.total());
        }
        if (topScore <= 0) {
            return;
        }

        for (var row : rows) {
            long memberId = row.memberId();
            long total = row.total();
            int delta = (int) Math.round(TOP_REWARD * (double) total / topScore);
            if (delta <= 0) {
                continue;
            }
            points.appendIfAbsent(
                    memberId,
                    delta,
                    "ASSESSMENT_REWARD",
                    "ASSESSMENT_REWARD:" + assessmentId + ":" + memberId,
                    clock.instant());
        }
    }
}
