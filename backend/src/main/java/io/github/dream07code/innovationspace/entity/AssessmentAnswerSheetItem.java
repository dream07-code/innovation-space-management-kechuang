package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 答题卡明细：每道客观题的作答、自动判分与人工阅卷结果。 */
@TableName("assessment_answer_sheet_item")
public class AssessmentAnswerSheetItem implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 所属答题卡 id */
    @TableId(value = "sheet_id", type = IdType.INPUT)
    private Long sheetId;

    /** 题目在考核中的顺序 */
    @TableField("position")
    private Integer position;

    /** 客观题 id */
    @TableField("question_id")
    private Long questionId;

    /** 学生作答（JSON） */
    @TableField("answer")
    private String answer;

    /** 自动判分是否正确（0/1） */
    @TableField("correct")
    private Integer correct;

    /** 得分 */
    @TableField("awarded")
    private Integer awarded;

    /** 自动判分得分 */
    @TableField("auto_awarded")
    private Integer autoAwarded;

    /** 人工阅卷分数 */
    @TableField("manual_score")
    private Integer manualScore;

    /** 阅卷评语 */
    @TableField("review_comment")
    private String reviewComment;

    /** 阅卷人账号 id */
    @TableField("reviewed_by")
    private Long reviewedBy;

    /** 阅卷时间（UTC） */
    @TableField("reviewed_at")
    private LocalDateTime reviewedAt;

    /** 乐观锁版本号 */
    @TableField("version")
    private Long version;

    public Long getSheetId() {
        return sheetId;
    }

    public void setSheetId(Long sheetId) {
        this.sheetId = sheetId;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public Long getQuestionId() {
        return questionId;
    }

    public void setQuestionId(Long questionId) {
        this.questionId = questionId;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public Integer getCorrect() {
        return correct;
    }

    public void setCorrect(Integer correct) {
        this.correct = correct;
    }

    public Integer getAwarded() {
        return awarded;
    }

    public void setAwarded(Integer awarded) {
        this.awarded = awarded;
    }

    public Integer getAutoAwarded() {
        return autoAwarded;
    }

    public void setAutoAwarded(Integer autoAwarded) {
        this.autoAwarded = autoAwarded;
    }

    public Integer getManualScore() {
        return manualScore;
    }

    public void setManualScore(Integer manualScore) {
        this.manualScore = manualScore;
    }

    public String getReviewComment() {
        return reviewComment;
    }

    public void setReviewComment(String reviewComment) {
        this.reviewComment = reviewComment;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(Long reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
