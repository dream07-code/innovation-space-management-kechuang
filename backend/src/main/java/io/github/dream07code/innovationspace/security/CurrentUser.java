package io.github.dream07code.innovationspace.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标在 Controller 方法参数上，直接拿到当前登录用户。
 *
 * <pre>{@code
 * public ApiResponse<PageResult<AnnouncementListVO>> list(@CurrentUser SessionPrincipal actor) { ... }
 * }</pre>
 *
 * 只在已登录的接口上有意义；未登录请求在 {@link BearerTokenAuthenticationFilter} 里就已经被拦成 401。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUser {
}
