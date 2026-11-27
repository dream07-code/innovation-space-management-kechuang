package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotNull;

/** 题目退役/删除：只带乐观锁版本号。 */
public record ProblemVersionRequest(@NotNull(message = "version 不能为空") Long version) implements Versioned {
}
