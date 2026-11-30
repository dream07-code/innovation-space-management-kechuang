package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 接口幂等记录：按调用者、方法、路径与幂等键缓存首次响应。 */
@TableName("api_idempotency")
public class ApiIdempotency implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 调用者账号 id */
    @TableField("actor_user_id")
    private Long actorUserId;

    /** HTTP 方法 */
    @TableField("http_method")
    private String httpMethod;

    /** 规范化后的请求路径 */
    @TableField("normalized_path")
    private String normalizedPath;

    /** 幂等键 */
    @TableField("idempotency_key")
    private String idempotencyKey;

    /** 请求体摘要 */
    @TableField("request_digest")
    private byte[] requestDigest;

    /** 首次响应的状态码 */
    @TableField("response_status")
    private Integer responseStatus;

    /** 首次响应体（JSON） */
    @TableField("response_body")
    private String responseBody;

    /** 首次响应涉及的资源 id */
    @TableField("resource_id")
    private Long resourceId;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 幂等记录过期时间（UTC） */
    @TableField("expires_at")
    private LocalDateTime expiresAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public void setActorUserId(Long actorUserId) {
        this.actorUserId = actorUserId;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public void setHttpMethod(String httpMethod) {
        this.httpMethod = httpMethod;
    }

    public String getNormalizedPath() {
        return normalizedPath;
    }

    public void setNormalizedPath(String normalizedPath) {
        this.normalizedPath = normalizedPath;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public byte[] getRequestDigest() {
        return requestDigest;
    }

    public void setRequestDigest(byte[] requestDigest) {
        this.requestDigest = requestDigest;
    }

    public Integer getResponseStatus() {
        return responseStatus;
    }

    public void setResponseStatus(Integer responseStatus) {
        this.responseStatus = responseStatus;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public void setResponseBody(String responseBody) {
        this.responseBody = responseBody;
    }

    public Long getResourceId() {
        return resourceId;
    }

    public void setResourceId(Long resourceId) {
        this.resourceId = resourceId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }
}
