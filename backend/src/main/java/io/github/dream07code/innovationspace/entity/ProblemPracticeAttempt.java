package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 题库练习记录：学生练习某题的一次运行判题结论与代码。 */
@TableName("problem_practice_attempt")
public class ProblemPracticeAttempt implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 题目 id */
    @TableField("problem_id")
    private Long problemId;

    /** 学生 id */
    @TableField("member_id")
    private Long memberId;

    /** 提交语言 */
    @TableField("language")
    private String language;

    /** 提交的代码原文 */
    @TableField("code")
    private String code;

    /** 判定结果 */
    @TableField("verdict")
    private String verdict;

    /** 安全错误分类（编译/运行错误摘要），没有时为 null */
    @TableField("safe_error")
    private String safeError;

    /** 通过的测试点数 */
    @TableField("passed_test_cases")
    private Integer passedTestCases;

    /** 测试点总数 */
    @TableField("total_test_cases")
    private Integer totalTestCases;

    /** 最多 3 条失败用例的 JSON 快照（字段已截断）；历史记录为 null */
    @TableField("failed_cases")
    private String failedCases;

    /** 判题耗时（毫秒） */
    @TableField("time_ms")
    private Integer timeMs;

    /** 判题内存（KB） */
    @TableField("memory_kb")
    private Integer memoryKb;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getProblemId() {
        return problemId;
    }

    public void setProblemId(Long problemId) {
        this.problemId = problemId;
    }

    public Long getMemberId() {
        return memberId;
    }

    public void setMemberId(Long memberId) {
        this.memberId = memberId;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getVerdict() {
        return verdict;
    }

    public void setVerdict(String verdict) {
        this.verdict = verdict;
    }

    public String getSafeError() {
        return safeError;
    }

    public void setSafeError(String safeError) {
        this.safeError = safeError;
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

    public String getFailedCases() {
        return failedCases;
    }

    public void setFailedCases(String failedCases) {
        this.failedCases = failedCases;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
