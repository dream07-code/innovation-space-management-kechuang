package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;

/** 考核条目：考核中每一题（编程题或客观题）的顺序与分值。 */
@TableName("assessment_item")
public class AssessmentItem implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 所属考核 id */
    @TableId(value = "assessment_id", type = IdType.INPUT)
    private Long assessmentId;

    /** 题目在考核中的顺序 */
    @TableField("position")
    private Integer position;

    /** 条目类型 PROGRAM/QUIZ */
    @TableField("item_type")
    private String itemType;

    /** 编程题 id（编程题条目填写） */
    @TableField("problem_id")
    private Long problemId;

    /** 客观题 id（客观题条目填写） */
    @TableField("question_id")
    private Long questionId;

    /** 题目分值（1~100） */
    @TableField("score")
    private Integer score;

    public Long getAssessmentId() {
        return assessmentId;
    }

    public void setAssessmentId(Long assessmentId) {
        this.assessmentId = assessmentId;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public String getItemType() {
        return itemType;
    }

    public void setItemType(String itemType) {
        this.itemType = itemType;
    }

    public Long getProblemId() {
        return problemId;
    }

    public void setProblemId(Long problemId) {
        this.problemId = problemId;
    }

    public Long getQuestionId() {
        return questionId;
    }

    public void setQuestionId(Long questionId) {
        this.questionId = questionId;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }
}
