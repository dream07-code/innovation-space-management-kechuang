package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 带原因的管理员操作（重置密码、移出、清零积分）。 */
public record MemberReasonRequest(
        @NotNull(message = "version 不能为空") Long version,
        @NotBlank(message = "原因不能为空") @Size(max = 1000, message = "原因最长 1000 字符") String reason)
        implements Versioned {
}
