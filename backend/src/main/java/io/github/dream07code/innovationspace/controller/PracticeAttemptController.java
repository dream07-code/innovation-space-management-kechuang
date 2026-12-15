package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.service.SubmissionReportService;
import io.github.dream07code.innovationspace.vo.PracticeAttemptDetailVO;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 题库练习记录端点：本人练习详情（重做回填代码）与练习的 AI 批改报告。 */
@RestController
@RequestMapping("/api/v1/practice-attempts")
public class PracticeAttemptController {

    private final SubmissionReportService reports;
    private final AssessmentProblemService problems;

    public PracticeAttemptController(SubmissionReportService reports, AssessmentProblemService problems) {
        this.reports = reports;
        this.problems = problems;
    }

    @GetMapping("/{attemptId}")
    public ApiResponse<PracticeAttemptDetailVO> detail(
            @PathVariable long attemptId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(problems.practiceAttempt(attemptId, actor));
    }

    /** 练习的 AI 批改报告：结构与提交报告一致，source=PRACTICE，只读不写成绩。 */
    @GetMapping("/{attemptId}/report")
    public ApiResponse<Map<String, Object>> report(
            @PathVariable long attemptId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.practiceReport(attemptId, actor));
    }
}
