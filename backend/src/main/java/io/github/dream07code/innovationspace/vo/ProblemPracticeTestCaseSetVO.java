package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 学生的练习测试点集合（不含正式测试点）。 */
public record ProblemPracticeTestCaseSetVO(List<ProblemTestCaseVO> practiceTestCases) {
}
