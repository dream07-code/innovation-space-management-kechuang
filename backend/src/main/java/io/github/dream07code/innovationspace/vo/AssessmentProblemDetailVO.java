package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 题目详情/列表条目（列表条目与详情同构，列表一页一次查出行，不再逐题回查）。
 * id 用字符串；source 缺省 MANUAL；ownerMemberId 非空表示学生 AI 生成的专属题。
 */
public record AssessmentProblemDetailVO(
        String id,
        String title,
        String summary,
        String description,
        String inputFormat,
        String outputFormat,
        List<ProblemExampleVO> examples,
        String difficulty,
        List<String> tags,
        Integer timeLimitMs,
        Integer memoryLimitKb,
        List<String> allowedLanguages,
        String judgeMode,
        String functionName,
        List<String> parameterTypes,
        String returnType,
        String status,
        String source,
        String ownerMemberId,
        Long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
