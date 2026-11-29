package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.QuizQuestionService;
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

/** 客观题库端点：仅负责人/管理员，学生在服务层按 404 处理。 */
@RestController
@RequestMapping("/api/v1/quiz-questions")
public class QuizQuestionController {

    private final QuizQuestionService service;

    public QuizQuestionController(QuizQuestionService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String ids,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.list(actor, page, size, type, status, keyword, ids));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result = service.create(request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/{questionId}")
    public ApiResponse<Map<String, Object>> get(
            @PathVariable long questionId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.get(questionId, actor));
    }

    @PatchMapping("/{questionId}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable long questionId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.update(questionId, request, actor));
    }

    @PostMapping("/{questionId}/retire")
    public ResponseEntity<ApiResponse<Map<String, Object>>> retire(
            @PathVariable long questionId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result = service.retire(questionId, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
