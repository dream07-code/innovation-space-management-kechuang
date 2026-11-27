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
        List<JudgeCaseResultVO> testCaseResults) {
}
