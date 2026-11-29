package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 考核管理端点：建卷、发布/关闭、成绩发布。 */
@RestController
@RequestMapping("/api/v1/assessments")
public class AssessmentController {

    private final AssessmentService service;

    public AssessmentController(AssessmentService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String directionId,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.list(actor, page, size, status, directionId));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result = service.create(request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/{assessmentId}")
    public ApiResponse<Map<String, Object>> get(
            @PathVariable long assessmentId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.get(assessmentId, actor));
    }

    @PatchMapping("/{assessmentId}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.update(assessmentId, request, actor));
    }

    @PostMapping("/{assessmentId}/publish")
    public ResponseEntity<ApiResponse<Map<String, Object>>> publish(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                service.command(assessmentId, request, actor, key, "publish");
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{assessmentId}/close")
    public ResponseEntity<ApiResponse<Map<String, Object>>> close(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                service.command(assessmentId, request, actor, key, "close");
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{assessmentId}/publish-results")
    public ResponseEntity<ApiResponse<Map<String, Object>>> publishResults(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                service.publishResults(assessmentId, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
