package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** AI 助教会话消息：会话中每一条用户或助手消息。 */
@TableName("tutor_message")
public class TutorMessageEntity implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属会话 id */
    @TableField("conversation_id")
    private Long conversationId;

    /** 角色 user/assistant */
    @TableField("role")
    private String role;

    /** 消息内容 */
    @TableField("content")
    private String content;

    /** 被引用的历史消息 id（同会话内，可空） */
    @TableField("quoted_message_id")
    private Long quotedMessageId;

    /** 被引用消息的角色快照 user/assistant（可空） */
    @TableField("quoted_role")
    private String quotedRole;

    /** 被引用消息的内容摘要快照（可空） */
    @TableField("quoted_content")
    private String quotedContent;

    /** 发送时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Long getQuotedMessageId() {
        return quotedMessageId;
    }

    public void setQuotedMessageId(Long quotedMessageId) {
        this.quotedMessageId = quotedMessageId;
    }

    public String getQuotedRole() {
        return quotedRole;
    }

    public void setQuotedRole(String quotedRole) {
        this.quotedRole = quotedRole;
    }

    public String getQuotedContent() {
        return quotedContent;
    }

    public void setQuotedContent(String quotedContent) {
        this.quotedContent = quotedContent;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
