package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 客观题库：选择题/判断题/填空题的题干、选项、答案与解析。 */
@TableName("quiz_question")
public class QuizQuestion implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 题型 SINGLE_CHOICE/MULTI_CHOICE/TRUE_FALSE/FILL_BLANK */
    @TableField("type")
    private String type;

    /** 题干 */
    @TableField("stem")
    private String stem;

    /** 选项（JSON） */
    @TableField("options")
    private String options;

    /** 正确答案（JSON） */
    @TableField("answer")
    private String answer;

    /** 解析 */
    @TableField("analysis")
    private String analysis;

    /** 标签（JSON） */
    @TableField("tags")
    private String tags;

    /** 状态 DRAFT/PUBLISHED/RETIRED */
    @TableField("status")
    private String status;

    /** 创建人账号 id */
    @TableField("created_by")
    private Long createdBy;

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

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getStem() {
        return stem;
    }

    public void setStem(String stem) {
        this.stem = stem;
    }

    public String getOptions() {
        return options;
    }

    public void setOptions(String options) {
        this.options = options;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public String getAnalysis() {
        return analysis;
    }

    public void setAnalysis(String analysis) {
        this.analysis = analysis;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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
}
