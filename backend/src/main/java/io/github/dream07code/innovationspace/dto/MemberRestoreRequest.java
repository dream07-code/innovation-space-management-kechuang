package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 恢复被移出的学生：原因至少 5 个字（恢复动作影响积分与观察期，必须写清楚）。 */
public record MemberRestoreRequest(
        @NotNull(message = "version 不能为空") Long version,
        @NotBlank(message = "原因不能为空")
                @Size(min = 5, max = 1000, message = "原因长度必须在 5 到 1000 字符之间")
                String reason) implements Versioned {
}
