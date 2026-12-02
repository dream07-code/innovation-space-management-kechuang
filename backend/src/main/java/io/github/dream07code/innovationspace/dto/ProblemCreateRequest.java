package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 建题请求。新建题目只允许函数传参模式（judgeMode 缺省 FUNCTION，STDIO 仅限存量题目）。
 * 深度校验（示例/标签/语言/测试点与函数签名匹配）在服务层做——它们依赖多字段组合关系，
 * 注解表达不了。
 */
public record ProblemCreateRequest(
        @NotBlank(message = "标题不能为空") @Size(max = 120, message = "标题最长 120 字符") String title,
        @NotBlank(message = "摘要不能为空") @Size(max = 300, message = "摘要最长 300 字符") String summary,
        @NotBlank(message = "题面不能为空") @Size(max = 20000, message = "题面最长 20000 字符") String description,
        @NotBlank(message = "输入格式不能为空") @Size(max = 5000, message = "输入格式最长 5000 字符") String inputFormat,
        @NotBlank(message = "输出格式不能为空") @Size(max = 5000, message = "输出格式最长 5000 字符") String outputFormat,
        // 旧契约只要求“是数组、最多 20 条”：空数组合法（导入题常见 examples: []），
        // 服务层 examples() 也按此口径，这里不能收紧成 @NotEmpty。
        @NotNull(message = "示例不能为空") @Size(max = 20, message = "示例最多 20 个")
                List<@NotNull ProblemExampleRequest> examples,
        @NotBlank(message = "难度不能为空")
                @Pattern(regexp = "EASY|MEDIUM|HARD", message = "难度只能是 EASY、MEDIUM 或 HARD")
                String difficulty,
        @NotNull(message = "标签不能为空") @Size(max = 20, message = "标签最多 20 个")
                List<@NotBlank @Size(max = 40, message = "单个标签最长 40 字符") String> tags,
        @NotNull(message = "时间限制不能为空")
                @Min(value = 100, message = "时间限制必须在 100 到 30000 毫秒之间")
                @Max(value = 30000, message = "时间限制必须在 100 到 30000 毫秒之间")
                Integer timeLimitMs,
        @NotNull(message = "内存限制不能为空")
                @Min(value = 1024, message = "内存限制必须在 1024 到 1048576 KB 之间")
                @Max(value = 1048576, message = "内存限制必须在 1024 到 1048576 KB 之间")
                Integer memoryLimitKb,
        @NotEmpty(message = "允许语言不能为空") @Size(max = 6, message = "允许语言最多 6 种")
                List<String> allowedLanguages,
        @Pattern(regexp = "FUNCTION|STDIO", message = "判题模式只能是 FUNCTION 或 STDIO") String judgeMode,
        @Size(max = 64, message = "函数名最长 64 字符")
                @Pattern(regexp = "[A-Za-z_][A-Za-z0-9_]*", message = "函数名必须以字母或下划线开头，只能含字母、数字与下划线")
                String functionName,
        @Size(max = 4, message = "参数最多 4 个") List<String> parameterTypes,
        String returnType,
        @NotEmpty(message = "正式测试点不能为空") List<@NotNull ProblemTestCaseRequest> assessmentTestCases,
        List<ProblemTestCaseRequest> practiceTestCases) {

    public ProblemCreateRequest {
        if (allowedLanguages != null) {
            allowedLanguages = List.copyOf(allowedLanguages);
        }
        if (parameterTypes == null) {
            parameterTypes = List.of();
        }
    }
}
