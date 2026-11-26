package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/**
 * 公告响应对象：发布、撤回的返回体与列表元素共用同一字段结构。
 * scope 为 COLLEGE（学院级）或 DIRECTION（方向级）。
 */
public record AnnouncementVO(
    String id,
    String title,
    String content,
    String scope,
    String directionId,
    String directionName,
    OffsetDateTime createdAt) {}
