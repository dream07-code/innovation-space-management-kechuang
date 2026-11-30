package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** AI 评价历史表：早期按版本记录的 AI 评分结果（V11 后不再新增）。 */
@TableName("ai_evaluation")
public class AiEvaluation implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属提交 id */
    @TableField("submission_id")
    private Long submissionId;

    /** 提交版本号 */
    @TableField("version")
    private Long version;

    /** 评价状态 PENDING/COMPLETE/FAILED/NEEDS_REVIEW */
    @TableField("status")
    private String status;

    /** AI 评分（0~100） */
    @TableField("score")
    private Integer score;

    /** 评分理由 */
    @TableField("reason")
    private String reason;

    /** 评分模型 */
    @TableField("model")
    private String model;

    /** 评分标准版本 */
    @TableField("rubric_version")
    private String rubricVersion;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getSubmissionId() {
        return submissionId;
    }

    public void setSubmissionId(Long submissionId) {
        this.submissionId = submissionId;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
