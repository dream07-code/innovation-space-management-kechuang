package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 考核提交：学生对某道编程题的一次代码提交及判题状态。 */
@TableName("assessment_submission")
public class AssessmentSubmission implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属考核 id */
    @TableField("assessment_id")
    private Long assessmentId;

    /** 题目 id */
    @TableField("problem_id")
    private Long problemId;

    /** 提交学生 id */
    @TableField("member_id")
    private Long memberId;

    /** 提交语言 */
    @TableField("language")
    private String language;

    /** 代码存放位置 */
    @TableField("code_locator")
    private String codeLocator;

    /** 代码哈希 */
    @TableField("code_hash")
    private byte[] codeHash;

    /** 判题状态 RECEIVED/JUDGING/JUDGED/FAILED/NEEDS_REVIEW */
    @TableField("status")
    private String status;

    /** 乐观锁版本号 */
    @TableField("version")
    private Long version;

    /** 提交时间（UTC） */
    @TableField("submitted_at")
    private LocalDateTime submittedAt;

    /** 更新时间（UTC） */
    @TableField("updated_at")
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getAssessmentId() {
        return assessmentId;
    }

    public void setAssessmentId(Long assessmentId) {
        this.assessmentId = assessmentId;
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

    public String getCodeLocator() {
        return codeLocator;
    }

    public void setCodeLocator(String codeLocator) {
        this.codeLocator = codeLocator;
    }

    public byte[] getCodeHash() {
        return codeHash;
    }

    public void setCodeHash(byte[] codeHash) {
        this.codeHash = codeHash;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(LocalDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
