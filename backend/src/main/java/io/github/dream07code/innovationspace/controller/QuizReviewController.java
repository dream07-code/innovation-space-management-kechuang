package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.QuizReviewService;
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

/** 填空人工阅卷端点：按题横向列表、批量评分、撤销与进度。 */
@RestController
@RequestMapping("/api/v1/assessments")
public class QuizReviewController {

    private final QuizReviewService service;

    public QuizReviewController(QuizReviewService service) {
        this.service = service;
    }

    @GetMapping("/{assessmentId}/quiz-review")
    public ApiResponse<Map<String, Object>> review(
            @PathVariable long assessmentId,
            @RequestParam long questionId,
            @RequestParam(defaultValue = "all") String filter,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int size,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(
                service.review(assessmentId, questionId, filter, page, size, actor));
    }

    @GetMapping("/{assessmentId}/quiz-review/summary")
    public ApiResponse<Map<String, Object>> summary(
            @PathVariable long assessmentId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.summary(assessmentId, actor));
    }

    @PostMapping("/{assessmentId}/quiz-review/scores")
    public ResponseEntity<ApiResponse<Map<String, Object>>> grade(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                service.grade(assessmentId, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{assessmentId}/quiz-review/scores/{sheetId}/{position}/revoke")
    public ResponseEntity<ApiResponse<Map<String, Object>>> revoke(
            @PathVariable long assessmentId,
            @PathVariable long sheetId,
            @PathVariable int position,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                service.revoke(assessmentId, sheetId, position, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
