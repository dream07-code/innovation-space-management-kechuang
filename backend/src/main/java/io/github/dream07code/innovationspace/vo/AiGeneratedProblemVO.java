package io.github.dream07code.innovationspace.vo;

import java.util.List;

/**
 * AI 出题的响应：题目（与详情接口同结构）+ 参考解法 + 测试点。
 *
 * <p>参考解法只在这一次生成结果里返回，题目详情接口不带——学生要的是「这道题怎么做」，
 * 而不是把答案挂在公开题面上。
 */
public record AiGeneratedProblemVO(
        AssessmentProblemDetailVO problem,
        String referenceCode,
        List<AiGeneratedTestCaseVO> testCases) {
}
