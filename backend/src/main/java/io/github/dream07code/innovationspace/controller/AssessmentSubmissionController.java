package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentSubmissionService;
import io.github.dream07code.innovationspace.service.SubmissionReportService;
import io.github.dream07code.innovationspace.service.SubmissionTutorService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** OJ 提交端点：学生提交代码、判题状态与结果、代码原文、AI 批改与助教。 */
@RestController
@RequestMapping("/api/v1")
public class AssessmentSubmissionController {

    private final AssessmentSubmissionService service;
    private final SubmissionReportService reports;
    private final SubmissionTutorService tutor;

    public AssessmentSubmissionController(
            AssessmentSubmissionService service,
            SubmissionReportService reports,
            SubmissionTutorService tutor) {
        this.service = service;
        this.reports = reports;
        this.tutor = tutor;
    }

    @PostMapping("/assessments/{assessmentId}/submissions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                service.create(assessmentId, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/assessment-submissions")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String assessmentId,
            @RequestParam(required = false) String problemId,
            @RequestParam(required = false) String memberId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String language,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(
                service.list(actor, page, size, assessmentId, problemId, memberId, status, language));
    }

    @GetMapping("/assessment-submissions/{submissionId}")
    public ApiResponse<Map<String, Object>> get(
            @PathVariable long submissionId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.get(submissionId, actor));
    }

    @GetMapping("/assessment-submissions/{submissionId}/code")
    public ApiResponse<Map<String, Object>> code(
            @PathVariable long submissionId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.code(submissionId, actor));
    }

    /** AI 批改报告：判题结果 + 错因解析 + 改进建议 + 推荐下一题，只读，不写成绩。 */
    @GetMapping("/assessment-submissions/{submissionId}/report")
    public ApiResponse<Map<String, Object>> report(
            @PathVariable long submissionId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.report(submissionId, actor));
    }

    /** AI 助教：就这次判题结果连续追问，上下文由服务端按提交 id 组装，不落库。 */
    @PostMapping("/assessment-submissions/{submissionId}/tutor")
    public ApiResponse<Map<String, Object>> tutor(
            @PathVariable long submissionId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(tutor.chat(submissionId, request, actor));
    }

    /** 中止批改报告 AI 助教正在进行的一次生成，立即中断上游模型调用。 */
    @PostMapping("/assessment-submissions/{submissionId}/tutor/cancel")
    public ApiResponse<Map<String, Object>> cancelTutor(
            @PathVariable long submissionId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(tutor.cancel(submissionId, request, actor));
    }
}
