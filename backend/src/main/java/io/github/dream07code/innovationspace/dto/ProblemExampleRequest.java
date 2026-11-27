package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 题面示例。 */
public record ProblemExampleRequest(
        @NotBlank(message = "示例输入不能为空") String input,
        @NotBlank(message = "示例输出不能为空") String output,
        @Size(max = 5000, message = "示例解释最长 5000 字符") String explanation) {
}
