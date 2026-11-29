package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * 答卷：混合考核（编程题 + 客观题）的组卷、答题、交卷与逐生明细。
 *
 * <p>响应是 JSON 文档（paper/items/detail 按角色与揭示口径裁剪），接口保持 Map 返回
 * 是有意偏离，理由同 ReportService；跨切片稳定签名 submitAllDrafts / submitExpiredDrafts
 * 供考核关闭联动（E 切片）与截止扫描调度共用。
 */
public interface AnswerSheetService {

    /** 组卷：PUBLISHED 且本方向可读；客观题条目绝不含 answer/analysis 列。 */
    Map<String, Object> paper(long assessmentId, SessionPrincipal actor);

    /** 草稿整体覆盖暂存：仅窗口开放内、DRAFT 状态可写。 */
    Map<String, Object> saveDraft(long assessmentId, Map<String, Object> request, SessionPrincipal actor);

    /** 交卷并同步判分（幂等）；窗口结束或已交卷时拒绝。 */
    IdempotentResponse<Map<String, Object>> submit(long assessmentId, SessionPrincipal actor, String key);

    /** 本人答卷：考核成绩发布前剥离一切判分字段，防止考试窗口内泄题。 */
    Map<String, Object> mySheet(long assessmentId, SessionPrincipal actor);

    /** 逐生答卷（负责人/管理员）；学生仅可知本人。 */
    PageResult<Map<String, Object>> sheets(
            long assessmentId, SessionPrincipal actor, int page, int size, Long memberId);

    /** 调度器入口：补交窗口已结束考核的全部 DRAFT 答卷并判分，返回处理数。 */
    int submitExpiredDrafts();

    /** 提前关闭联动：不限窗口补交该考核全部 DRAFT 答卷并判分，返回处理数。 */
    int submitAllDrafts(long assessmentId);
}
