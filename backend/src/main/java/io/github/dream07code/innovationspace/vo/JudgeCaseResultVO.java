package io.github.dream07code.innovationspace.vo;

/** 练习/试运行的单个测试点结果：输入、期望输出与学生程序的实际输出。 */
public record JudgeCaseResultVO(
        int position,
        String input,
        String expectedOutput,
        String actualOutput,
        String verdict,
        int timeMs,
        int memoryKb,
        String safeError) {
}
