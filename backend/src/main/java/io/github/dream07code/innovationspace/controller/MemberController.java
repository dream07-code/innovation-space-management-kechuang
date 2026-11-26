package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.dto.MemberCorrectionRequest;
import io.github.dream07code.innovationspace.dto.MemberCreateRequest;
import io.github.dream07code.innovationspace.dto.MemberPointsRequest;
import io.github.dream07code.innovationspace.dto.MemberReasonRequest;
import io.github.dream07code.innovationspace.dto.MemberRestoreRequest;
import io.github.dream07code.innovationspace.dto.MemberUpdateRequest;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.MemberService;
import io.github.dream07code.innovationspace.vo.MemberVO;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人员管理。actor() 静态方法暂被未迁移的控制器共用，等全部控制器改用
 * {@code @CurrentUser} 后统一删除。
 */
@RestController
@RequestMapping("/api/v1/members")
public class MemberController {

    private final MemberService members;

    public MemberController(MemberService members) {
        this.members = members;
    }

    public static SessionPrincipal actor() {
        return (SessionPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    @GetMapping
    public ApiResponse<PageResult<MemberVO>> list(
            @CurrentUser SessionPrincipal actor,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String directionId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status) {
        return ApiResponse.success(members.list(actor, page, size, directionId, keyword, status));
    }

    @GetMapping("/{memberId}")
    public ApiResponse<MemberVO> get(@PathVariable long memberId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(members.get(memberId, actor));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MemberVO>> create(
            @Valid @RequestBody MemberCreateRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.create(request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PatchMapping("/{memberId}")
    public ApiResponse<MemberVO> update(
            @PathVariable long memberId,
            @Valid @RequestBody MemberUpdateRequest request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(members.update(memberId, request, actor));
    }

    @PostMapping("/{memberId}/account-corrections")
    public ResponseEntity<ApiResponse<MemberVO>> correct(
            @PathVariable long memberId,
            @Valid @RequestBody MemberCorrectionRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                memberId, request, actor, key, "/api/v1/members/" + memberId + "/account-corrections",
                () -> members.correct(memberId, request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{memberId}/points")
    public ApiResponse<MemberVO> addPoints(
            @PathVariable long memberId,
            @Valid @RequestBody MemberPointsRequest request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(members.addPoints(memberId, request, actor));
    }

    @PostMapping("/{memberId}/points/reset")
    public ResponseEntity<ApiResponse<MemberVO>> resetPoints(
            @PathVariable long memberId,
            @Valid @RequestBody MemberReasonRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                memberId, request, actor, key, "/api/v1/members/" + memberId + "/points/reset",
                () -> members.resetPoints(memberId, request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{memberId}/delete")
    public ResponseEntity<ApiResponse<MemberVO>> delete(
            @PathVariable long memberId,
            @Valid @RequestBody MemberReasonRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                memberId, request, actor, key, "/api/v1/members/" + memberId + "/delete",
                () -> members.delete(memberId, request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{memberId}/restore")
    public ResponseEntity<ApiResponse<MemberVO>> restore(
            @PathVariable long memberId,
            @Valid @RequestBody MemberRestoreRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                memberId, request, actor, key, "/api/v1/members/" + memberId + "/restore",
                () -> members.restore(memberId, request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{memberId}/password-reset")
    public ResponseEntity<ApiResponse<MemberVO>> resetPassword(
            @PathVariable long memberId,
            @Valid @RequestBody MemberReasonRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                memberId, request, actor, key, "/api/v1/members/" + memberId + "/password-reset",
                () -> members.reset(memberId, request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
