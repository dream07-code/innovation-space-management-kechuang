package io.github.dream07code.innovationspace.vo;

/** 学生看板的近期考核：一场考核取本人最后一次提交；成绩未发布不下发分数。 */
public record StudentAssessmentVO(
        String assessmentId,
        String title,
        String status,
        boolean resultsPublished,
        String submissionStatus,
        String technicalVerdict,
        Integer finalScore,
        String scoreSource) {
}
