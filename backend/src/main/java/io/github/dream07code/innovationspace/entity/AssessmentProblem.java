package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 题库题目：编程题的题面、资源限制、判题模式与来源。 */
@TableName("assessment_problem")
public class AssessmentProblem implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 标题 */
    @TableField("title")
    private String title;

    /** 摘要 */
    @TableField("summary")
    private String summary;

    /** 题目描述 */
    @TableField("description")
    private String description;

    /** 输入格式 */
    @TableField("input_format")
    private String inputFormat;

    /** 输出格式 */
    @TableField("output_format")
    private String outputFormat;

    /** 样例（JSON） */
    @TableField("examples")
    private String examples;

    /** 难度 EASY/MEDIUM/HARD */
    @TableField("difficulty")
    private String difficulty;

    /** 标签（JSON） */
    @TableField("tags")
    private String tags;

    /** 时间限制（毫秒） */
    @TableField("time_limit_ms")
    private Integer timeLimitMs;

    /** 内存限制（KB） */
    @TableField("memory_limit_kb")
    private Integer memoryLimitKb;

    /** 允许的编程语言（JSON） */
    @TableField("allowed_languages")
    private String allowedLanguages;

    /** 判题模式 STDIO/FUNCTION */
    @TableField("judge_mode")
    private String judgeMode;

    /** 函数名（函数式判题时使用） */
    @TableField("function_name")
    private String functionName;

    /** 参数类型列表（JSON） */
    @TableField("parameter_types")
    private String parameterTypes;

    /** 返回类型 */
    @TableField("return_type")
    private String returnType;

    /** 测试数据存放位置 */
    @TableField("test_data_locator")
    private String testDataLocator;

    /** 题目来源 MANUAL/AI */
    @TableField("source")
    private String source;

    /** 出题学生 id（AI 生成时填写） */
    @TableField("owner_member_id")
    private Long ownerMemberId;

    /** 状态 DRAFT/PUBLISHED/RETIRED */
    @TableField("status")
    private String status;

    /** 乐观锁版本号 */
    @TableField("version")
    private Long version;

    /** 创建人账号 id */
    @TableField("created_by")
    private Long createdBy;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 更新时间（UTC） */
    @TableField("updated_at")
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getInputFormat() {
        return inputFormat;
    }

    public void setInputFormat(String inputFormat) {
        this.inputFormat = inputFormat;
    }

    public String getOutputFormat() {
        return outputFormat;
    }

    public void setOutputFormat(String outputFormat) {
        this.outputFormat = outputFormat;
    }

    public String getExamples() {
        return examples;
    }

    public void setExamples(String examples) {
        this.examples = examples;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public Integer getTimeLimitMs() {
        return timeLimitMs;
    }

    public void setTimeLimitMs(Integer timeLimitMs) {
        this.timeLimitMs = timeLimitMs;
    }

    public Integer getMemoryLimitKb() {
        return memoryLimitKb;
    }

    public void setMemoryLimitKb(Integer memoryLimitKb) {
        this.memoryLimitKb = memoryLimitKb;
    }

    public String getAllowedLanguages() {
        return allowedLanguages;
    }

    public void setAllowedLanguages(String allowedLanguages) {
        this.allowedLanguages = allowedLanguages;
    }

    public String getJudgeMode() {
        return judgeMode;
    }

    public void setJudgeMode(String judgeMode) {
        this.judgeMode = judgeMode;
    }

    public String getFunctionName() {
        return functionName;
    }

    public void setFunctionName(String functionName) {
        this.functionName = functionName;
    }

    public String getParameterTypes() {
        return parameterTypes;
    }

    public void setParameterTypes(String parameterTypes) {
        this.parameterTypes = parameterTypes;
    }

    public String getReturnType() {
        return returnType;
    }

    public void setReturnType(String returnType) {
        this.returnType = returnType;
    }

    public String getTestDataLocator() {
        return testDataLocator;
    }

    public void setTestDataLocator(String testDataLocator) {
        this.testDataLocator = testDataLocator;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public Long getOwnerMemberId() {
        return ownerMemberId;
    }

    public void setOwnerMemberId(Long ownerMemberId) {
        this.ownerMemberId = ownerMemberId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
