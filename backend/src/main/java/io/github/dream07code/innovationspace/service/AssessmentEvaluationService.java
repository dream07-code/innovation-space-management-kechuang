package io.github.dream07code.innovationspace.service;

/**
 * OJ 考核计分：判题完成后重算成绩。
 *
 * <p>不再调用任何 AI 模型：自动分直接按通过的测试点比例计算，人工评分可随时覆盖；
 * 历史 ai_evaluation 表保留但不再写入或读取。
 */
public interface AssessmentEvaluationService {

    /** 判题完成后重算成绩（自动分按通过测试点计算，人工分优先）。 */
    void evaluateAfterJudge(long submissionId);

    /** 重新汇总某个提交的成绩（人工评分之后也调用）。 */
    void refreshResult(long submissionId);
}
