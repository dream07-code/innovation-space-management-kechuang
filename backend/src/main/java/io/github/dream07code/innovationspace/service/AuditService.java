package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.SessionPrincipal;

/**
 * 审计日志：所有敏感操作（建号、改权限、撤公告、发成绩……）都要留一条，
 * {@code result} 记录成败，{@code reason} 只放操作原因，不放请求原文。
 */
public interface AuditService {

    /**
     * 记一条成功的审计日志。
     *
     * @param action       动作名，全大写下划线（如 ANNOUNCEMENT_WITHDRAWN）
     * @param resourceType 资源类型（如 ASSESSMENT、MEMBER）
     * @param summary      人可读的摘要，进管理端审计查询页
     */
    void record(SessionPrincipal actor, String action, String resourceType, Long resourceId, String summary);
}
