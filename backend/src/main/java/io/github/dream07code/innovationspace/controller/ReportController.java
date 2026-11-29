package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.enums.ReportType;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.ReportService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 日报/周报：草稿、合并修改、提交、人工评分。路由按报告类型区分。 */
@RestController
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    // ---- 日报 ----

    @GetMapping("/api/v1/daily-reports")
    public ApiResponse<PageResult<Map<String, Object>>> dailyList(
            @CurrentUser SessionPrincipal actor,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long directionId,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String scoreStatus) {
        return ApiResponse.success(reports.list(
                ReportType.DAILY, actor, page, size, memberId, directionId, fromDate, toDate, status, scoreStatus));
    }

    @PostMapping("/api/v1/daily-reports")
    public ResponseEntity<ApiResponse<Map<String, Object>>> daily(
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result = reports.create(ReportType.DAILY, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/api/v1/daily-reports/{reportId}")
    public ApiResponse<Map<String, Object>> dailyGet(
            @PathVariable long reportId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.get(reportId, actor));
    }

    @PostMapping("/api/v1/daily-reports/{reportId}/submit")
    public ResponseEntity<ApiResponse<Map<String, Object>>> dailySubmit(
            @PathVariable long reportId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        long version = request.get("version") instanceof Number n ? n.longValue() : 0;
        IdempotentResponse<Map<String, Object>> result = reports.submit(reportId, version, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PatchMapping("/api/v1/daily-reports/{reportId}")
    public ApiResponse<Map<String, Object>> dailyUpdate(
            @PathVariable long reportId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.update(reportId, request, actor, ReportType.DAILY));
    }

    @PostMapping("/api/v1/daily-reports/{reportId}/score")
    public ApiResponse<Map<String, Object>> dailyScore(
            @PathVariable long reportId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.manualScore(reportId, request, actor, ReportType.DAILY));
    }

    // ---- 周报 ----

    @GetMapping("/api/v1/weekly-reports")
    public ApiResponse<PageResult<Map<String, Object>>> weeklyList(
            @CurrentUser SessionPrincipal actor,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long directionId,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String scoreStatus) {
        return ApiResponse.success(reports.list(
                ReportType.WEEKLY, actor, page, size, memberId, directionId, fromDate, toDate, status, scoreStatus));
    }

    @PostMapping("/api/v1/weekly-reports")
    public ResponseEntity<ApiResponse<Map<String, Object>>> weekly(
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result = reports.create(ReportType.WEEKLY, request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/api/v1/weekly-reports/{reportId}")
    public ApiResponse<Map<String, Object>> weeklyGet(
            @PathVariable long reportId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.get(reportId, actor));
    }

    @PostMapping("/api/v1/weekly-reports/{reportId}/submit")
    public ResponseEntity<ApiResponse<Map<String, Object>>> weeklySubmit(
            @PathVariable long reportId,
            @RequestBody Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        long version = request.get("version") instanceof Number n ? n.longValue() : 0;
        IdempotentResponse<Map<String, Object>> result = reports.submit(reportId, version, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PatchMapping("/api/v1/weekly-reports/{reportId}")
    public ApiResponse<Map<String, Object>> weeklyUpdate(
            @PathVariable long reportId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.update(reportId, request, actor, ReportType.WEEKLY));
    }

    @PostMapping("/api/v1/weekly-reports/{reportId}/score")
    public ApiResponse<Map<String, Object>> weeklyScore(
            @PathVariable long reportId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(reports.manualScore(reportId, request, actor, ReportType.WEEKLY));
    }
}
