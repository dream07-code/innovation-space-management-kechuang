package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 练习/试运行的判题结果。 */
public record JudgeRunVO(
        String verdict,
        int passedTestCases,
        int totalTestCases,
        int timeMs,
        int memoryKb,
        String safeError,
        List<JudgeCaseResultVO> testCaseResults,
        /** 本次练习留痕的记录 id，用于查看 AI 批改报告；试运行或留痕写入失败时为 null。 */
        String attemptId) {
}
