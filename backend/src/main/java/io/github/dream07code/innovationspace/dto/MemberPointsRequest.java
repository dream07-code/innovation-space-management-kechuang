package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 管理员手工加分：只能加正整数分，不需要原因与幂等键（每次调用独立累计）。
 *
 * <p>用 BigDecimal 而不是 Integer：Jackson 默认开启 ACCEPT_FLOAT_AS_INT，会把 {@code 1.5}
 * 静默截断成 {@code 1} 再交给 @Min 校验，小数分值就成了合法值（旧实现是 Map +
 * 「doubleValue != intValue 就 400」的严格口径）。{@code @Digits(fraction = 0)} 在绑定阶段
 * 直接拒掉小数，服务层再 {@code intValueExact()} 取整。
 */
public record MemberPointsRequest(
        @NotNull(message = "points 不能为空")
                @DecimalMin(value = "1", message = "points 必须是正整数")
                @DecimalMax(value = "2147483647", message = "points 过大")
                @Digits(integer = 10, fraction = 0, message = "points 必须是正整数")
                BigDecimal points) {
}
