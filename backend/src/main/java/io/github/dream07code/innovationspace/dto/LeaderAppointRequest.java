package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 任命方向负责人：角色变更 + 授权方向，一次幂等操作完成。 */
public record LeaderAppointRequest(
        @NotNull(message = "memberId 不能为空") Long memberId,
        @NotNull(message = "version 不能为空") Long version,
        @NotEmpty(message = "managedDirectionIds 不能为空")
                List<@Size(max = 19, message = "方向 id 过长") String> managedDirectionIds,
        @NotBlank(message = "原因不能为空") @Size(max = 1000, message = "原因最长 1000 字符") String reason)
        implements Versioned {
}
