package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 题目的正式测试点与练习测试点集合（管理端）。 */
public record ProblemTestCaseSetVO(
        List<ProblemTestCaseVO> assessmentTestCases,
        List<ProblemTestCaseVO> practiceTestCases) {
}
