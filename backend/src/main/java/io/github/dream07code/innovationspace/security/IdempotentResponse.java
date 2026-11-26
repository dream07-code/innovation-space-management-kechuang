package io.github.dream07code.innovationspace.security;

import io.github.dream07code.innovationspace.common.api.ApiResponse;

/**
 * 幂等命令的执行结果：HTTP 状态码加上统一响应体。
 *
 * <p>第一次执行时 body 就是服务层构造的 {@link ApiResponse}；重放时 body 是从库里读回来的
 * {@code JsonNode}。两者序列化出来的 JSON 完全一样，Controller 原样返回即可。
 */
public record IdempotentResponse<T>(int status, ApiResponse<T> body) {

    public static <T> IdempotentResponse<T> of(int status, ApiResponse<T> body) {
        return new IdempotentResponse<>(status, body);
    }
}
