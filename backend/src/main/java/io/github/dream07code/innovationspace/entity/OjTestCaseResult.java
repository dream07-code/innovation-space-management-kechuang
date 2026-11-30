package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 逐测试点判题结果：每个测试点的判定、资源消耗与用于展示的预览。 */
@TableName("oj_test_case_result")
public class OjTestCaseResult implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 对应的提交 id */
    @TableId(value = "submission_id", type = IdType.INPUT)
    private Long submissionId;

    /** 测试点序号（1~100） */
    @TableField("position")
    private Integer position;

    /** 判定结果 */
    @TableField("verdict")
    private String verdict;

    /** 运行耗时（毫秒） */
    @TableField("time_ms")
    private Integer timeMs;

    /** 内存占用（KB） */
    @TableField("memory_kb")
    private Integer memoryKb;

    /** 安全截断后的错误信息 */
    @TableField("safe_error")
    private String safeError;

    /** 输入预览（截断） */
    @TableField("input_preview")
    private String inputPreview;

    /** 实际输出预览（截断） */
    @TableField("actual_output")
    private String actualOutput;

    /** 期望输出预览（截断） */
    @TableField("expected_output")
    private String expectedOutput;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public Long getSubmissionId() {
        return submissionId;
    }

    public void setSubmissionId(Long submissionId) {
        this.submissionId = submissionId;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public String getVerdict() {
        return verdict;
    }

    public void setVerdict(String verdict) {
        this.verdict = verdict;
    }

    public Integer getTimeMs() {
        return timeMs;
    }

    public void setTimeMs(Integer timeMs) {
        this.timeMs = timeMs;
    }

    public Integer getMemoryKb() {
        return memoryKb;
    }

    public void setMemoryKb(Integer memoryKb) {
        this.memoryKb = memoryKb;
    }

    public String getSafeError() {
        return safeError;
    }

    public void setSafeError(String safeError) {
        this.safeError = safeError;
    }

    public String getInputPreview() {
        return inputPreview;
    }

    public void setInputPreview(String inputPreview) {
        this.inputPreview = inputPreview;
    }

    public String getActualOutput() {
        return actualOutput;
    }

    public void setActualOutput(String actualOutput) {
        this.actualOutput = actualOutput;
    }

    public String getExpectedOutput() {
        return expectedOutput;
    }

    public void setExpectedOutput(String expectedOutput) {
        this.expectedOutput = expectedOutput;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
