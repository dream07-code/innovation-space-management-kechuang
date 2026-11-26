package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 刷新令牌请求。 */
public record RefreshRequest(
        @NotBlank(message = "refreshToken 不能为空") @Size(max = 4096, message = "refreshToken 过长")
        String refreshToken) {

    @Override
    public String toString() {
        return "RefreshRequest[redacted]";
    }
}
