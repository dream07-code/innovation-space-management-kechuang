package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 报告人工复核：对需要复核的评分给出最终分。 */
@TableName("report_review")
public class ReportReview implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属报告 id */
    @TableField("report_id")
    private Long reportId;

    /** 被复核的报告版本 id */
    @TableField("report_version_id")
    private Long reportVersionId;

    /** 复核状态 PENDING/RESOLVED/STALE */
    @TableField("status")
    private String status;

    /** 原始评分 */
    @TableField("original_score")
    private Integer originalScore;

    /** 复核后评分 */
    @TableField("resolved_score")
    private Integer resolvedScore;

    /** 复核理由 */
    @TableField("reason")
    private String reason;

    /** 复核人账号 id */
    @TableField("resolved_by")
    private Long resolvedBy;

    /** 乐观锁版本号 */
    @TableField("version")
    private Long version;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 复核完成时间（UTC） */
    @TableField("resolved_at")
    private LocalDateTime resolvedAt;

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

    public Integer getOriginalScore() {
        return originalScore;
    }

    public void setOriginalScore(Integer originalScore) {
        this.originalScore = originalScore;
    }

    public Integer getResolvedScore() {
        return resolvedScore;
    }

    public void setResolvedScore(Integer resolvedScore) {
        this.resolvedScore = resolvedScore;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getResolvedBy() {
        return resolvedBy;
    }

    public void setResolvedBy(Long resolvedBy) {
        this.resolvedBy = resolvedBy;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }
}
