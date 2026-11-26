package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 管理员手工加分：只能加正整数分，不需要原因与幂等键（每次调用独立累计）。 */
public record MemberPointsRequest(
        @NotNull(message = "points 不能为空")
                @Min(value = 1, message = "points 必须是正整数")
                @Max(value = Integer.MAX_VALUE, message = "points 过大")
                Integer points) {
}
