package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 账号：登录账号、角色与认证状态，学院管理员不关联成员。 */
@TableName("app_user")
public class AppUser implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 关联成员 id（学院管理员为空） */
    @TableField("member_id")
    private Long memberId;

    /** 登录账号 */
    @TableField("account")
    private String account;

    /** 密码哈希 */
    @TableField("password_hash")
    private String passwordHash;

    /** 角色 COLLEGE_ADMIN/DIRECTION_LEADER/STUDENT */
    @TableField("role")
    private String role;

    /** 是否必须修改初始密码 */
    @TableField("must_change_password")
    private Boolean mustChangePassword;

    /** 账号状态 ENABLED/DISABLED */
    @TableField("status")
    private String status;

    /** 显示名称 */
    @TableField("display_name")
    private String displayName;

    /** 认证版本号，改密后递增使旧会话失效 */
    @TableField("auth_revision")
    private Long authRevision;

    /** 最近登录时间（UTC） */
    @TableField("last_login_at")
    private LocalDateTime lastLoginAt;

    /** 乐观锁版本号 */
    @TableField("version")
    private Long version;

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

    public String getAccount() {
        return account;
    }

    public void setAccount(String account) {
        this.account = account;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public Boolean getMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(Boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Long getAuthRevision() {
        return authRevision;
    }

    public void setAuthRevision(Long authRevision) {
        this.authRevision = authRevision;
    }

    public LocalDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(LocalDateTime lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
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
