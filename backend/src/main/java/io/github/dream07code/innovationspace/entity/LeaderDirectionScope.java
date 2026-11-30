package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 方向负责人管辖范围：一个负责人账号可管理的方向。 */
@TableName("leader_direction_scope")
public class LeaderDirectionScope implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 负责人账号 id */
    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;

    /** 被授权管辖的方向 id */
    @TableField("direction_id")
    private Long directionId;

    /** 授权时间（UTC） */
    @TableField("granted_at")
    private LocalDateTime grantedAt;

    /** 授权人账号 id */
    @TableField("granted_by")
    private Long grantedBy;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getDirectionId() {
        return directionId;
    }

    public void setDirectionId(Long directionId) {
        this.directionId = directionId;
    }

    public LocalDateTime getGrantedAt() {
        return grantedAt;
    }

    public void setGrantedAt(LocalDateTime grantedAt) {
        this.grantedAt = grantedAt;
    }

    public Long getGrantedBy() {
        return grantedBy;
    }

    public void setGrantedBy(Long grantedBy) {
        this.grantedBy = grantedBy;
    }
}
