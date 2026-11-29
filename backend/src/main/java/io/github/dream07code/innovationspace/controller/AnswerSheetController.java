package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AnswerSheetService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 试卷与答题卡端点：学生作答、交卷判分、逐生明细下发。 */
@RestController
@RequestMapping("/api/v1/assessments")
public class AnswerSheetController {

    private final AnswerSheetService service;

    public AnswerSheetController(AnswerSheetService service) {
        this.service = service;
    }

    @GetMapping("/{assessmentId}/paper")
    public ApiResponse<Map<String, Object>> paper(
            @PathVariable long assessmentId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.paper(assessmentId, actor));
    }

    @PutMapping("/{assessmentId}/answer-sheet")
    public ApiResponse<Map<String, Object>> saveDraft(
            @PathVariable long assessmentId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.saveDraft(assessmentId, request, actor));
    }

    @PostMapping("/{assessmentId}/answer-sheet/submit")
    public ResponseEntity<ApiResponse<Map<String, Object>>> submit(
            @PathVariable long assessmentId,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result = service.submit(assessmentId, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/{assessmentId}/my-answer-sheet")
    public ApiResponse<Map<String, Object>> mySheet(
            @PathVariable long assessmentId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.mySheet(assessmentId, actor));
    }

    @GetMapping("/{assessmentId}/answer-sheets")
    public ApiResponse<PageResult<Map<String, Object>>> sheets(
            @PathVariable long assessmentId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long memberId,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(service.sheets(assessmentId, actor, page, size, memberId));
    }
}
