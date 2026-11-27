package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 学生看板：个人总览 + 学习进度 + 近期报告/考核/积分 + 排名。 */
public record DashboardStudentVO(
        String range,
        StudentOverviewVO overview,
        StudentProgressVO progress,
        List<StudentReportVO> reports,
        List<StudentAssessmentVO> assessments,
        List<StudentPointVO> points,
        StudentRankingVO rankingPreview) {
}
