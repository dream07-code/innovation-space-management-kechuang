package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 一个测试点：标准输入与期望输出（长度各上限 1MB，服务层校验）。 */
public record ProblemTestCaseRequest(
        @NotBlank(message = "测试点输入不能为空") @Size(max = 1_000_000, message = "测试点输入过长") String input,
        @NotBlank(message = "期望输出不能为空") @Size(max = 1_000_000, message = "期望输出过长") String expectedOutput) {
}
