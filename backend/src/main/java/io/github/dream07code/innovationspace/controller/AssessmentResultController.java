package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentResultService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 考核成绩端点：逐提交明细与按成员汇总。 */
@RestController
@RequestMapping("/api/v1/assessments")
public class AssessmentResultController {

    private final AssessmentResultService service;

    public AssessmentResultController(AssessmentResultService service) {
        this.service = service;
    }

    @GetMapping("/{assessmentId}/results")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @PathVariable long assessmentId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long memberId,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.list(assessmentId, actor, page, size, memberId));
    }

    /** 按成员汇总的成绩：每人一行，总分与得分率。 */
    @GetMapping("/{assessmentId}/member-scores")
    public ApiResponse<Map<String, Object>> memberScores(
            @PathVariable long assessmentId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.memberScores(assessmentId, actor, page, size));
    }
}
