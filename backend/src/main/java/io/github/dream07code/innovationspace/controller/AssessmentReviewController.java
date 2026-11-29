package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentReviewService;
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

/**
 * 人工评阅接口。
 *
 * <p>OJ 考核取消 AI 评分后，这里只保留人工批阅的查询与提交；人工分覆盖按测试点计算的自动分。
 */
@RestController
@RequestMapping("/api/v1/assessment-submissions")
public class AssessmentReviewController {

    private final AssessmentReviewService reviews;

    public AssessmentReviewController(AssessmentReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/{submissionId}/reviews")
    public ApiResponse<PageResult<Map<String, Object>>> listReviews(
            @PathVariable long submissionId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reviews.list(submissionId, actor, page, size));
    }

    @PostMapping("/{submissionId}/reviews")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createReview(
            @PathVariable long submissionId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                reviews.create(submissionId, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
