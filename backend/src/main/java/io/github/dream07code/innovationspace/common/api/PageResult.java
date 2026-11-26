package io.github.dream07code.innovationspace.common.api;

import java.util.List;

/**
 * 分页结果的统一外壳，序列化后是 {@code {"items": [...], "page": 1, "size": 20, "total": 39}}，
 * 与前端和 OpenAPI 契约里约定的结构一致。
 */
public record PageResult<T>(List<T> items, int page, int size, long total) {

    public static <T> PageResult<T> of(List<T> items, int page, int size, long total) {
        return new PageResult<>(items, page, size, total);
    }

    /** 空页：查询没有命中任何记录时用，避免各处手写 {@code List.of()}。 */
    public static <T> PageResult<T> empty(int page, int size) {
        return new PageResult<>(List.of(), page, size, 0L);
    }
}
