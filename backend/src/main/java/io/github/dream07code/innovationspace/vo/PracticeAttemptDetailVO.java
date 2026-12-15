package io.github.dream07code.innovationspace.vo;

/**
 * 单次题库练习记录详情（仅本人可见）。
 *
 * <p>给「批改报告 → 重做本题」回填编辑器用：练习不产生正式提交号，
 * 回填代码只能按练习记录 id 取，而不是走考核提交详情。
 */
public record PracticeAttemptDetailVO(
        String id,
        String problemId,
        String language,
        String code,
        String verdict,
        int passedTestCases,
        int totalTestCases,
        String createdAt) {
}
