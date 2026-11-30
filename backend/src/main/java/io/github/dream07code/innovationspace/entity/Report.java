package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 报告：学生提交的日报/周报及其评分、积分发放状态。 */
@TableName("report")
public class Report implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 提交成员 id */
    @TableField("member_id")
    private Long memberId;

    /** 所属方向 id */
    @TableField("direction_id")
    private Long directionId;

    /** 报告类型 DAILY/WEEKLY */
    @TableField("report_type")
    private String reportType;

    /** 日报日期 */
    @TableField("report_date")
    private LocalDate reportDate;

    /** 周报起始日期 */
    @TableField("week_start")
    private LocalDate weekStart;

    /** 周报结束日期 */
    @TableField("week_end")
    private LocalDate weekEnd;

    /** 报告状态 DRAFT/SUBMITTED */
    @TableField("status")
    private String status;

    /** 当前版本号 */
    @TableField("current_version")
    private Long currentVersion;

    /** 首次提交时间（UTC） */
    @TableField("first_submitted_at")
    private LocalDateTime firstSubmittedAt;

    /** 评分状态 NOT_REQUESTED/QUEUED/PROCESSING/SCORED/RETRYING/REVIEW_REQUIRED/MANUAL/STALE */
    @TableField("score_status")
    private String scoreStatus;

    /** 最终评分（1~3） */
    @TableField("final_score")
    private Integer finalScore;

    /** 评分理由 */
    @TableField("score_reason")
    private String scoreReason;

    /** 已发放积分 */
    @TableField("awarded_points")
    private Integer awardedPoints;

    /** 可编辑截止时间（UTC） */
    @TableField("editable_until")
    private LocalDateTime editableUntil;

    /** 评分标准版本 */
    @TableField("rubric_version")
    private String rubricVersion;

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

    public Long getMemberId() {
        return memberId;
    }

    public void setMemberId(Long memberId) {
        this.memberId = memberId;
    }

    public Long getDirectionId() {
        return directionId;
    }

    public void setDirectionId(Long directionId) {
        this.directionId = directionId;
    }

    public String getReportType() {
        return reportType;
    }

    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    public LocalDate getReportDate() {
        return reportDate;
    }

    public void setReportDate(LocalDate reportDate) {
        this.reportDate = reportDate;
    }

    public LocalDate getWeekStart() {
        return weekStart;
    }

    public void setWeekStart(LocalDate weekStart) {
        this.weekStart = weekStart;
    }

    public LocalDate getWeekEnd() {
        return weekEnd;
    }

    public void setWeekEnd(LocalDate weekEnd) {
        this.weekEnd = weekEnd;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getCurrentVersion() {
        return currentVersion;
    }

    public void setCurrentVersion(Long currentVersion) {
        this.currentVersion = currentVersion;
    }

    public LocalDateTime getFirstSubmittedAt() {
        return firstSubmittedAt;
    }

    public void setFirstSubmittedAt(LocalDateTime firstSubmittedAt) {
        this.firstSubmittedAt = firstSubmittedAt;
    }

    public String getScoreStatus() {
        return scoreStatus;
    }

    public void setScoreStatus(String scoreStatus) {
        this.scoreStatus = scoreStatus;
    }

    public Integer getFinalScore() {
        return finalScore;
    }

    public void setFinalScore(Integer finalScore) {
        this.finalScore = finalScore;
    }

    public String getScoreReason() {
        return scoreReason;
    }

    public void setScoreReason(String scoreReason) {
        this.scoreReason = scoreReason;
    }

    public Integer getAwardedPoints() {
        return awardedPoints;
    }

    public void setAwardedPoints(Integer awardedPoints) {
        this.awardedPoints = awardedPoints;
    }

    public LocalDateTime getEditableUntil() {
        return editableUntil;
    }

    public void setEditableUntil(LocalDateTime editableUntil) {
        this.editableUntil = editableUntil;
    }

    public String getRubricVersion() {
        return rubricVersion;
    }

    public void setRubricVersion(String rubricVersion) {
        this.rubricVersion = rubricVersion;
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
