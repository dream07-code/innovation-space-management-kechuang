package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 登录请求。学号即账号；密码不落日志，toString 也保持脱敏。 */
public record LoginRequest(
        @NotBlank(message = "账号不能为空") @Size(max = 64, message = "账号最长 64 字符") String account,
        @NotBlank(message = "密码不能为空") @Size(max = 128, message = "密码最长 128 字符") String password) {

    @Override
    public String toString() {
        return "LoginRequest[redacted]";
    }
}
