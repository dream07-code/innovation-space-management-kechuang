package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 考核成绩：一次提交的技术判定、自动分、人工分与最终分。 */
@TableName("assessment_result")
public class AssessmentResult implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 对应的提交 id */
    @TableId(value = "submission_id", type = IdType.INPUT)
    private Long submissionId;

    /** 技术判定结果 */
    @TableField("technical_verdict")
    private String technicalVerdict;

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

    /** 自动分（按通过测试点比例计算） */
    @TableField("auto_score")
    private Integer autoScore;

    /** 人工分 */
    @TableField("human_score")
    private Integer humanScore;

    /** 最终分 */
    @TableField("final_score")
    private Integer finalScore;

    /** 分数来源 HUMAN/AUTO/PENDING */
    @TableField("score_source")
    private String scoreSource;

    /** 成绩状态 PENDING/COMPLETE/NEEDS_REVIEW */
    @TableField("result_status")
    private String resultStatus;

    /** 发布时间（UTC） */
    @TableField("published_at")
    private LocalDateTime publishedAt;

    /** 更新时间（UTC） */
    @TableField("updated_at")
    private LocalDateTime updatedAt;

    public Long getSubmissionId() {
        return submissionId;
    }

    public void setSubmissionId(Long submissionId) {
        this.submissionId = submissionId;
    }

    public String getTechnicalVerdict() {
        return technicalVerdict;
    }

    public void setTechnicalVerdict(String technicalVerdict) {
        this.technicalVerdict = technicalVerdict;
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

    public Integer getAutoScore() {
        return autoScore;
    }

    public void setAutoScore(Integer autoScore) {
        this.autoScore = autoScore;
    }

    public Integer getHumanScore() {
        return humanScore;
    }

    public void setHumanScore(Integer humanScore) {
        this.humanScore = humanScore;
    }

    public Integer getFinalScore() {
        return finalScore;
    }

    public void setFinalScore(Integer finalScore) {
        this.finalScore = finalScore;
    }

    public String getScoreSource() {
        return scoreSource;
    }

    public void setScoreSource(String scoreSource) {
        this.scoreSource = scoreSource;
    }

    public String getResultStatus() {
        return resultStatus;
    }

    public void setResultStatus(String resultStatus) {
        this.resultStatus = resultStatus;
    }

    public LocalDateTime getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(LocalDateTime publishedAt) {
        this.publishedAt = publishedAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
