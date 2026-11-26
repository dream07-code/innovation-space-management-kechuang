package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.dto.LeaderAppointRequest;
import io.github.dream07code.innovationspace.dto.LeaderUpdateRequest;
import io.github.dream07code.innovationspace.dto.MemberReasonRequest;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.LeaderService;
import io.github.dream07code.innovationspace.service.MemberService;
import io.github.dream07code.innovationspace.vo.MemberVO;
import jakarta.validation.Valid;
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

/** 方向负责人管理，全部仅学院管理员可用；任命/撤销走幂等键。 */
@RestController
@RequestMapping("/api/v1/direction-leaders")
public class LeaderController {

    private final LeaderService leaders;
    private final MemberService members;

    public LeaderController(LeaderService leaders, MemberService members) {
        this.leaders = leaders;
        this.members = members;
    }

    @GetMapping
    public ApiResponse<PageResult<MemberVO>> list(
            @CurrentUser SessionPrincipal actor,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String directionId) {
        return ApiResponse.success(leaders.list(actor, page, size, directionId));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MemberVO>> appoint(
            @Valid @RequestBody LeaderAppointRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                request.memberId(), request, actor, key, "/api/v1/direction-leaders",
                () -> leaders.appoint(request.memberId(), request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PatchMapping("/{memberId}")
    public ApiResponse<MemberVO> update(
            @PathVariable long memberId,
            @Valid @RequestBody LeaderUpdateRequest request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(leaders.update(memberId, request, actor));
    }

    @PostMapping("/{memberId}/revoke")
    public ResponseEntity<ApiResponse<MemberVO>> revoke(
            @PathVariable long memberId,
            @Valid @RequestBody MemberReasonRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<MemberVO> result = members.adminAction(
                memberId, request, actor, key, "/api/v1/direction-leaders/" + memberId + "/revoke",
                () -> leaders.revoke(memberId, request, actor));
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
