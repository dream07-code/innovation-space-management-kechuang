package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** OJ 判题汇总：一次提交的判题结论、通过测试点数与资源消耗。 */
@TableName("oj_judge_result")
public class OjJudgeResultEntity implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 对应的提交 id */
    @TableId(value = "submission_id", type = IdType.INPUT)
    private Long submissionId;

    /** 判定结果 */
    @TableField("verdict")
    private String verdict;

    /** 通过的测试点数 */
    @TableField("passed_test_cases")
    private Integer passedTestCases;

    /** 测试点总数 */
    @TableField("total_test_cases")
    private Integer totalTestCases;

    /** 运行耗时（毫秒） */
    @TableField("time_ms")
    private Integer timeMs;

    /** 内存占用（KB） */
    @TableField("memory_kb")
    private Integer memoryKb;

    /** 安全截断后的错误信息 */
    @TableField("safe_error")
    private String safeError;

    /** 判题时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public Long getSubmissionId() {
        return submissionId;
    }

    public void setSubmissionId(Long submissionId) {
        this.submissionId = submissionId;
    }

    public String getVerdict() {
        return verdict;
    }

    public void setVerdict(String verdict) {
        this.verdict = verdict;
    }

    public Integer getPassedTestCases() {
        return passedTestCases;
    }

    public void setPassedTestCases(Integer passedTestCases) {
        this.passedTestCases = passedTestCases;
    }

    public Integer getTotalTestCases() {
        return totalTestCases;
    }

    public void setTotalTestCases(Integer totalTestCases) {
        this.totalTestCases = totalTestCases;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
