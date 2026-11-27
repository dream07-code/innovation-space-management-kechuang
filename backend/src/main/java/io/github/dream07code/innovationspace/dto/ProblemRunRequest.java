package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 练习/试运行请求：只接受语言与代码，多带字段直接拒绝。 */
public record ProblemRunRequest(
        @NotBlank(message = "language 不能为空")
                @Pattern(regexp = "java|python|cpp|javascript|go|rust", message = "language 取值不合法")
                String language,
        @NotBlank(message = "code 不能为空") @Size(max = 200000, message = "代码最长 200000 字符") String code) {
}
