package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 学号更正：连带改登录账号，因此必须给原因留审计。 */
public record MemberCorrectionRequest(
        @NotNull(message = "version 不能为空") Long version,
        @NotBlank(message = "新学号不能为空")
                @Size(max = 32, message = "学号最长 32 字符")
                @Pattern(regexp = "[A-Za-z0-9_-]+", message = "学号只能是字母、数字、下划线或连字符")
                String newStudentNo,
        @NotBlank(message = "原因不能为空") @Size(max = 1000, message = "原因最长 1000 字符") String reason)
        implements Versioned {
}
