package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 报告评分任务：AI 评分的排队、执行与重试状态。 */
@TableName("report_scoring_task")
public class ReportScoringTask implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属报告 id */
    @TableField("report_id")
    private Long reportId;

    /** 被评分的报告版本 id */
    @TableField("report_version_id")
    private Long reportVersionId;

    /** 任务状态 QUEUED/PROCESSING/SCORED/RETRYING/REVIEW_REQUIRED/FAILED/STALE */
    @TableField("status")
    private String status;

    /** 评分服务提供方 */
    @TableField("provider")
    private String provider;

    /** 评分模型 */
    @TableField("model")
    private String model;

    /** 评分标准版本 */
    @TableField("rubric_version")
    private String rubricVersion;

    /** 已尝试次数 */
    @TableField("attempt")
    private Integer attempt;

    /** 评分结果 */
    @TableField("score")
    private Integer score;

    /** 评分理由 */
    @TableField("reason")
    private String reason;

    /** 安全错误码 */
    @TableField("safe_error_code")
    private String safeErrorCode;

    /** 下次重试时间（UTC） */
    @TableField("next_retry_at")
    private LocalDateTime nextRetryAt;

    /** 开始处理时间（UTC） */
    @TableField("started_at")
    private LocalDateTime startedAt;

    /** 完成时间（UTC） */
    @TableField("finished_at")
    private LocalDateTime finishedAt;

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

    public Long getReportId() {
        return reportId;
    }

    public void setReportId(Long reportId) {
        this.reportId = reportId;
    }

    public Long getReportVersionId() {
        return reportVersionId;
    }

    public void setReportVersionId(Long reportVersionId) {
        this.reportVersionId = reportVersionId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getRubricVersion() {
        return rubricVersion;
    }

    public void setRubricVersion(String rubricVersion) {
        this.rubricVersion = rubricVersion;
    }

    public Integer getAttempt() {
        return attempt;
    }

    public void setAttempt(Integer attempt) {
        this.attempt = attempt;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getSafeErrorCode() {
        return safeErrorCode;
    }

    public void setSafeErrorCode(String safeErrorCode) {
        this.safeErrorCode = safeErrorCode;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(LocalDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(LocalDateTime finishedAt) {
        this.finishedAt = finishedAt;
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
