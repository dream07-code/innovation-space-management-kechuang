package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 考核：一场考试或练习的基本信息、时间窗与状态。 */
@TableName("assessment")
public class Assessment implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 标题 */
    @TableField("title")
    private String title;

    /** 描述 */
    @TableField("description")
    private String description;

    /** 所属方向 id */
    @TableField("direction_id")
    private Long directionId;

    /** 状态 DRAFT/PUBLISHED/CLOSED/ARCHIVED */
    @TableField("status")
    private String status;

    /** 是否开启积分奖励 */
    @TableField("points_enabled")
    private Boolean pointsEnabled;

    /** 开始时间（UTC） */
    @TableField("start_at")
    private LocalDateTime startAt;

    /** 结束时间（UTC） */
    @TableField("end_at")
    private LocalDateTime endAt;

    /** 允许的编程语言（JSON） */
    @TableField("allowed_languages")
    private String allowedLanguages;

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

    /** 成绩发布时间（UTC） */
    @TableField("results_published_at")
    private LocalDateTime resultsPublishedAt;

    /** 成绩发布人账号 id */
    @TableField("results_published_by")
    private Long resultsPublishedBy;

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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Long getDirectionId() {
        return directionId;
    }

    public void setDirectionId(Long directionId) {
        this.directionId = directionId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Boolean getPointsEnabled() {
        return pointsEnabled;
    }

    public void setPointsEnabled(Boolean pointsEnabled) {
        this.pointsEnabled = pointsEnabled;
    }

    public LocalDateTime getStartAt() {
        return startAt;
    }

    public void setStartAt(LocalDateTime startAt) {
        this.startAt = startAt;
    }

    public LocalDateTime getEndAt() {
        return endAt;
    }

    public void setEndAt(LocalDateTime endAt) {
        this.endAt = endAt;
    }

    public String getAllowedLanguages() {
        return allowedLanguages;
    }

    public void setAllowedLanguages(String allowedLanguages) {
        this.allowedLanguages = allowedLanguages;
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

    public LocalDateTime getResultsPublishedAt() {
        return resultsPublishedAt;
    }

    public void setResultsPublishedAt(LocalDateTime resultsPublishedAt) {
        this.resultsPublishedAt = resultsPublishedAt;
    }

    public Long getResultsPublishedBy() {
        return resultsPublishedBy;
    }

    public void setResultsPublishedBy(Long resultsPublishedBy) {
        this.resultsPublishedBy = resultsPublishedBy;
    }
}
