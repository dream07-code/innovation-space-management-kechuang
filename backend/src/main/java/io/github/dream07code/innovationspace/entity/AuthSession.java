package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 会话：访问令牌与刷新令牌的哈希、有效期及吊销状态。 */
@TableName("auth_session")
public class AuthSession implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属账号 id */
    @TableField("user_id")
    private Long userId;

    /** 访问令牌哈希 */
    @TableField("access_token_hash")
    private byte[] accessTokenHash;

    /** 刷新令牌哈希 */
    @TableField("refresh_token_hash")
    private byte[] refreshTokenHash;

    /** 刷新令牌族 id */
    @TableField("refresh_family_id")
    private String refreshFamilyId;

    /** 会话类型 NORMAL/PASSWORD_CHANGE */
    @TableField("session_type")
    private String sessionType;

    /** 创建会话时的认证版本号 */
    @TableField("auth_revision")
    private Long authRevision;

    /** 访问令牌过期时间（UTC） */
    @TableField("access_expires_at")
    private LocalDateTime accessExpiresAt;

    /** 刷新令牌过期时间（UTC） */
    @TableField("refresh_expires_at")
    private LocalDateTime refreshExpiresAt;

    /** 最近一次刷新令牌轮换时间（UTC） */
    @TableField("rotated_at")
    private LocalDateTime rotatedAt;

    /** 吊销时间（UTC） */
    @TableField("revoked_at")
    private LocalDateTime revokedAt;

    /** 吊销原因 */
    @TableField("revoke_reason")
    private String revokeReason;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 最近使用时间（UTC） */
    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public byte[] getAccessTokenHash() {
        return accessTokenHash;
    }

    public void setAccessTokenHash(byte[] accessTokenHash) {
        this.accessTokenHash = accessTokenHash;
    }

    public byte[] getRefreshTokenHash() {
        return refreshTokenHash;
    }

    public void setRefreshTokenHash(byte[] refreshTokenHash) {
        this.refreshTokenHash = refreshTokenHash;
    }

    public String getRefreshFamilyId() {
        return refreshFamilyId;
    }

    public void setRefreshFamilyId(String refreshFamilyId) {
        this.refreshFamilyId = refreshFamilyId;
    }

    public String getSessionType() {
        return sessionType;
    }

    public void setSessionType(String sessionType) {
        this.sessionType = sessionType;
    }

    public Long getAuthRevision() {
        return authRevision;
    }

    public void setAuthRevision(Long authRevision) {
        this.authRevision = authRevision;
    }

    public LocalDateTime getAccessExpiresAt() {
        return accessExpiresAt;
    }

    public void setAccessExpiresAt(LocalDateTime accessExpiresAt) {
        this.accessExpiresAt = accessExpiresAt;
    }

    public LocalDateTime getRefreshExpiresAt() {
        return refreshExpiresAt;
    }

    public void setRefreshExpiresAt(LocalDateTime refreshExpiresAt) {
        this.refreshExpiresAt = refreshExpiresAt;
    }

    public LocalDateTime getRotatedAt() {
        return rotatedAt;
    }

    public void setRotatedAt(LocalDateTime rotatedAt) {
        this.rotatedAt = rotatedAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
    }

    public String getRevokeReason() {
        return revokeReason;
    }

    public void setRevokeReason(String revokeReason) {
        this.revokeReason = revokeReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getLastUsedAt() {
        return lastUsedAt;
    }

    public void setLastUsedAt(LocalDateTime lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
    }
}
