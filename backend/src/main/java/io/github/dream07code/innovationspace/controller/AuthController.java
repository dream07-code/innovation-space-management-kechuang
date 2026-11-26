package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.dto.ChangePasswordRequest;
import io.github.dream07code.innovationspace.dto.LoginRequest;
import io.github.dream07code.innovationspace.dto.RefreshRequest;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.RateLimitService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.security.TokenService;
import io.github.dream07code.innovationspace.service.AuthService;
import io.github.dream07code.innovationspace.vo.CurrentUserVO;
import io.github.dream07code.innovationspace.vo.SessionVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 登录/刷新/登出/改密/当前身份。认证端点按 IP+凭据摘要限流，防爆破。 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService auth;
    private final SessionService sessions;
    private final RateLimitService rate;
    private final TokenService tokens;

    public AuthController(AuthService auth, SessionService sessions, RateLimitService rate, TokenService tokens) {
        this.auth = auth;
        this.sessions = sessions;
        this.rate = rate;
        this.tokens = tokens;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<SessionVO>> login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        rate.check("login:" + http.getRemoteAddr() + ":" + tokens.digest(request.account()));
        var issued = auth.login(request.account(), request.password());
        return noStore(ApiResponse.success(session(issued)));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<SessionVO>> refresh(
            @Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        rate.check("refresh:" + http.getRemoteAddr() + ":" + tokens.digest(request.refreshToken()));
        var result = auth.refresh(request.refreshToken());
        if (!result.success()) {
            return ResponseEntity.status(401)
                    .cacheControl(CacheControl.noStore())
                    .body(new ApiResponse<>("REFRESH_TOKEN_INVALID", "Refresh token invalid", null));
        }
        return noStore(ApiResponse.success(session(result.session())));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request) {
        String token = bearer(request);
        if (token != null) {
            sessions.revokeSession(token, "LOGOUT");
        }
        return noStore(ApiResponse.success(null));
    }

    @GetMapping("/me")
    public ApiResponse<CurrentUserVO> me(@CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(auth.me(actor));
    }

    @PutMapping("/password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest http,
            @CurrentUser SessionPrincipal actor) {
        rate.check("password:" + http.getRemoteAddr() + ":" + tokens.digest(bearer(http)));
        auth.changePassword(actor, request.oldPassword(), request.newPassword());
        return noStore(ApiResponse.success(null));
    }

    private SessionVO session(SessionService.IssuedSession issued) {
        return new SessionVO(
                issued.accessToken(),
                issued.refreshToken(),
                "Bearer",
                issued.expiresIn(),
                issued.refreshExpiresIn(),
                issued.mustChangePassword(),
                auth.identity(issued.userId()));
    }

    private static String bearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        return header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
    }

    /** 认证响应都不许缓存：token 一旦进代理缓存就等于泄露。 */
    private static <T> ResponseEntity<ApiResponse<T>> noStore(ApiResponse<T> body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
