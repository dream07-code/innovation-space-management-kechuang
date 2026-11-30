package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 学习画像：每个学生一行的做题、提交与得分聚合快照。 */
@TableName("tutor_learning_profile")
public class TutorLearningProfile implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 学生 id */
    @TableId(value = "member_id", type = IdType.INPUT)
    private Long memberId;

    /** 尝试过的题目数 */
    @TableField("attempted_problems")
    private Integer attemptedProblems;

    /** 通过的题目数 */
    @TableField("passed_problems")
    private Integer passedProblems;

    /** 通过率（0~100） */
    @TableField("pass_rate")
    private Integer passRate;

    /** 提交次数 */
    @TableField("submission_count")
    private Integer submissionCount;

    /** 平均分（0~100） */
    @TableField("average_score")
    private Integer averageScore;

    /** 最近提交时间（UTC） */
    @TableField("last_submitted_at")
    private LocalDateTime lastSubmittedAt;

    /** 薄弱知识点（JSON） */
    @TableField("weak_points")
    private String weakPoints;

    /** 学习建议（JSON） */
    @TableField("recommendations")
    private String recommendations;

    /** 快照时间（UTC） */
    @TableField("snapshot_at")
    private LocalDateTime snapshotAt;

    public Long getMemberId() {
        return memberId;
    }

    public void setMemberId(Long memberId) {
        this.memberId = memberId;
    }

    public Integer getAttemptedProblems() {
        return attemptedProblems;
    }

    public void setAttemptedProblems(Integer attemptedProblems) {
        this.attemptedProblems = attemptedProblems;
    }

    public Integer getPassedProblems() {
        return passedProblems;
    }

    public void setPassedProblems(Integer passedProblems) {
        this.passedProblems = passedProblems;
    }

    public Integer getPassRate() {
        return passRate;
    }

    public void setPassRate(Integer passRate) {
        this.passRate = passRate;
    }

    public Integer getSubmissionCount() {
        return submissionCount;
    }

    public void setSubmissionCount(Integer submissionCount) {
        this.submissionCount = submissionCount;
    }

    public Integer getAverageScore() {
        return averageScore;
    }

    public void setAverageScore(Integer averageScore) {
        this.averageScore = averageScore;
    }

    public LocalDateTime getLastSubmittedAt() {
        return lastSubmittedAt;
    }

    public void setLastSubmittedAt(LocalDateTime lastSubmittedAt) {
        this.lastSubmittedAt = lastSubmittedAt;
    }

    public String getWeakPoints() {
        return weakPoints;
    }

    public void setWeakPoints(String weakPoints) {
        this.weakPoints = weakPoints;
    }

    public String getRecommendations() {
        return recommendations;
    }

    public void setRecommendations(String recommendations) {
        this.recommendations = recommendations;
    }

    public LocalDateTime getSnapshotAt() {
        return snapshotAt;
    }

    public void setSnapshotAt(LocalDateTime snapshotAt) {
        this.snapshotAt = snapshotAt;
    }
}
