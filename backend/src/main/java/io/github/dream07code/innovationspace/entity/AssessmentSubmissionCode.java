package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 考核提交的代码原文：按提交保存学生提交的代码。 */
@TableName("assessment_submission_code")
public class AssessmentSubmissionCode implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 对应的提交 id */
    @TableId(value = "submission_id", type = IdType.INPUT)
    private Long submissionId;

    /** 提交的代码原文 */
    @TableField("code_text")
    private String codeText;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public Long getSubmissionId() {
        return submissionId;
    }

    public void setSubmissionId(Long submissionId) {
        this.submissionId = submissionId;
    }

    public String getCodeText() {
        return codeText;
    }

    public void setCodeText(String codeText) {
        this.codeText = codeText;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
