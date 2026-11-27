package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 取消 AI 出题：requestId 与生成请求里的一致。 */
public record AiCancelRequest(
        @NotBlank(message = "requestId 不能为空") @Size(max = 64, message = "requestId 最长 64 字符")
        String requestId) {
}
