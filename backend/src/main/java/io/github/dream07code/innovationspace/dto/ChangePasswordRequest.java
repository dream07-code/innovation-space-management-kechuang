package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 首次/自主改密请求。新密码的长度与策略校验在服务层做（要与初始口令区分）。 */
public record ChangePasswordRequest(
        @NotBlank(message = "原密码不能为空") @Size(max = 128, message = "原密码过长") String oldPassword,
        @NotBlank(message = "新密码不能为空") String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[redacted]";
    }
}
