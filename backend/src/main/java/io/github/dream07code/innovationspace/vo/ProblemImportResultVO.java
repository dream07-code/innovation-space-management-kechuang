package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 批量导入结果：成功清单与逐条错误（index 对应请求里的 problems 下标）。 */
public record ProblemImportResultVO(
        int importedCount,
        List<String> problemIds,
        List<ProblemImportErrorVO> errors) {
}
