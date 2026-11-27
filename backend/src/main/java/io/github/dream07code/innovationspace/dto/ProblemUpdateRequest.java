package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 题目修改（PATCH）。区分「没传」与「传 null」：命令行读写模式（存量题）下
 * functionName/parameterTypes/returnType 会显式传 null 清空，所以用带 provided 标志的类。
 * 字段合法性在这里粗校验，跨字段组合校验（判题模式 × 函数签名 × 测试点）在服务层。
 */
public class ProblemUpdateRequest implements Versioned {

    @NotNull(message = "version 不能为空")
    private Long version;

    @Size(max = 120, message = "标题最长 120 字符")
    private String title;
    private boolean titleProvided;

    @Size(max = 300, message = "摘要最长 300 字符")
    private String summary;
    private boolean summaryProvided;

    @Size(max = 20000, message = "题面最长 20000 字符")
    private String description;
    private boolean descriptionProvided;

    @Size(max = 5000, message = "输入格式最长 5000 字符")
    private String inputFormat;
    private boolean inputFormatProvided;

    @Size(max = 5000, message = "输出格式最长 5000 字符")
    private String outputFormat;
    private boolean outputFormatProvided;

    private List<ProblemExampleRequest> examples;
    private boolean examplesProvided;

    @Pattern(regexp = "EASY|MEDIUM|HARD", message = "难度只能是 EASY、MEDIUM 或 HARD")
    private String difficulty;
    private boolean difficultyProvided;

    private List<String> tags;
    private boolean tagsProvided;

    @Min(value = 100, message = "时间限制必须在 100 到 30000 毫秒之间")
    @Max(value = 30000, message = "时间限制必须在 100 到 30000 毫秒之间")
    private Integer timeLimitMs;
    private boolean timeLimitMsProvided;

    @Min(value = 1024, message = "内存限制必须在 1024 到 1048576 KB 之间")
    @Max(value = 1048576, message = "内存限制必须在 1024 到 1048576 KB 之间")
    private Integer memoryLimitKb;
    private boolean memoryLimitKbProvided;

    private List<String> allowedLanguages;
    private boolean allowedLanguagesProvided;

    private List<ProblemTestCaseRequest> assessmentTestCases;
    private boolean assessmentTestCasesProvided;

    private List<ProblemTestCaseRequest> practiceTestCases;
    private boolean practiceTestCasesProvided;

    @Pattern(regexp = "FUNCTION|STDIO", message = "判题模式只能是 FUNCTION 或 STDIO")
    private String judgeMode;
    private boolean judgeModeProvided;

    @Pattern(regexp = "[A-Za-z_][A-Za-z0-9_]*", message = "函数名必须以字母或下划线开头，只能含字母、数字与下划线")
    private String functionName;
    private boolean functionNameProvided;

    private List<String> parameterTypes;
    private boolean parameterTypesProvided;

    private String returnType;
    private boolean returnTypeProvided;

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    @Override
    public Long version() {
        return version;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
        this.titleProvided = true;
    }

    public boolean isTitleProvided() {
        return titleProvided;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
        this.summaryProvided = true;
    }

    public boolean isSummaryProvided() {
        return summaryProvided;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
        this.descriptionProvided = true;
    }

    public boolean isDescriptionProvided() {
        return descriptionProvided;
    }

    public String getInputFormat() {
        return inputFormat;
    }

    public void setInputFormat(String inputFormat) {
        this.inputFormat = inputFormat;
        this.inputFormatProvided = true;
    }

    public boolean isInputFormatProvided() {
        return inputFormatProvided;
    }

    public String getOutputFormat() {
        return outputFormat;
    }

    public void setOutputFormat(String outputFormat) {
        this.outputFormat = outputFormat;
        this.outputFormatProvided = true;
    }

    public boolean isOutputFormatProvided() {
        return outputFormatProvided;
    }

    public List<ProblemExampleRequest> getExamples() {
        return examples;
    }

    public void setExamples(List<ProblemExampleRequest> examples) {
        this.examples = examples;
        this.examplesProvided = true;
    }

    public boolean isExamplesProvided() {
        return examplesProvided;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
        this.difficultyProvided = true;
    }

    public boolean isDifficultyProvided() {
        return difficultyProvided;
    }

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
        this.tagsProvided = true;
    }

    public boolean isTagsProvided() {
        return tagsProvided;
    }

    public Integer getTimeLimitMs() {
        return timeLimitMs;
    }

    public void setTimeLimitMs(Integer timeLimitMs) {
        this.timeLimitMs = timeLimitMs;
        this.timeLimitMsProvided = true;
    }

    public boolean isTimeLimitMsProvided() {
        return timeLimitMsProvided;
    }

    public Integer getMemoryLimitKb() {
        return memoryLimitKb;
    }

    public void setMemoryLimitKb(Integer memoryLimitKb) {
        this.memoryLimitKb = memoryLimitKb;
        this.memoryLimitKbProvided = true;
    }

    public boolean isMemoryLimitKbProvided() {
        return memoryLimitKbProvided;
    }

    public List<String> getAllowedLanguages() {
        return allowedLanguages;
    }

    public void setAllowedLanguages(List<String> allowedLanguages) {
        this.allowedLanguages = allowedLanguages;
        this.allowedLanguagesProvided = true;
    }

    public boolean isAllowedLanguagesProvided() {
        return allowedLanguagesProvided;
    }

    public List<ProblemTestCaseRequest> getAssessmentTestCases() {
        return assessmentTestCases;
    }

    public void setAssessmentTestCases(List<ProblemTestCaseRequest> assessmentTestCases) {
        this.assessmentTestCases = assessmentTestCases;
        this.assessmentTestCasesProvided = true;
    }

    public boolean isAssessmentTestCasesProvided() {
        return assessmentTestCasesProvided;
    }

    public List<ProblemTestCaseRequest> getPracticeTestCases() {
        return practiceTestCases;
    }

    public void setPracticeTestCases(List<ProblemTestCaseRequest> practiceTestCases) {
        this.practiceTestCases = practiceTestCases;
        this.practiceTestCasesProvided = true;
    }

    public boolean isPracticeTestCasesProvided() {
        return practiceTestCasesProvided;
    }

    public String getJudgeMode() {
        return judgeMode;
    }

    public void setJudgeMode(String judgeMode) {
        this.judgeMode = judgeMode;
        this.judgeModeProvided = true;
    }

    public boolean isJudgeModeProvided() {
        return judgeModeProvided;
    }

    public String getFunctionName() {
        return functionName;
    }

    public void setFunctionName(String functionName) {
        this.functionName = functionName;
        this.functionNameProvided = true;
    }

    public boolean isFunctionNameProvided() {
        return functionNameProvided;
    }

    public List<String> getParameterTypes() {
        return parameterTypes;
    }

    public void setParameterTypes(List<String> parameterTypes) {
        this.parameterTypes = parameterTypes;
        this.parameterTypesProvided = true;
    }

    public boolean isParameterTypesProvided() {
        return parameterTypesProvided;
    }

    public String getReturnType() {
        return returnType;
    }

    public void setReturnType(String returnType) {
        this.returnType = returnType;
        this.returnTypeProvided = true;
    }

    public boolean isReturnTypeProvided() {
        return returnTypeProvided;
    }
}
