package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.AuditLogVO;
import java.util.Map;

/**
 * 审计日志：所有敏感操作（建号、改权限、撤公告、发成绩……）都要留一条，
 * {@code result} 记录成败，{@code reason} 只放操作原因，不放请求原文。
 */
public interface AuditService {

    /** 记一条成功的审计日志（无附加细节）。 */
    void record(SessionPrincipal actor, String action, String resourceType, Long resourceId, String summary);

    /**
     * 登录这类"还没有会话"的场景：直接记账号 id。
     *
     * @param actorUserId 触发动作的账号 id
     */
    void record(Long actorUserId, String action, String resourceType, Long resourceId, String summary);

    /**
     * 带附加细节与原因的版本，一次写入完成，不再 UPDATE 回填。
     *
     * @param detail 只放 id、数量这类事实字段（旧学号/新学号、积分数），不放请求原文
     */
    void recordWithDetail(
            SessionPrincipal actor,
            String action,
            String resourceType,
            Long resourceId,
            String reason,
            String summary,
            Map<String, Object> detail);

    /** 管理端审计查询：按资源 id、动作名过滤，时间倒序分页。 */
    PageResult<AuditLogVO> page(SessionPrincipal actor, int page, int size, Long resourceId, String action);
}
