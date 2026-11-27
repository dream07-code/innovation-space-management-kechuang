package io.github.dream07code.innovationspace.vo;

/** 批量导入的单条错误：index 是 0 起的下标（0 表示请求级错误）。 */
public record ProblemImportErrorVO(int index, String code) {
}
