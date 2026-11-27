package io.github.dream07code.innovationspace.vo;

/** AI 生成的单个测试点。boundary 标记边界用例（题目要求至少 1 个）。 */
public record AiGeneratedTestCaseVO(
        int position,
        String input,
        String expectedOutput,
        boolean boundary) {
}
