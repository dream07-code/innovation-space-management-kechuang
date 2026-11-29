package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * 填空题人工阅卷：按题横向列表、批量评分、撤销与进度统计。
 *
 * <p>响应是 JSON 文档（assessment/question/progress + 分页字段），接口保持 Map 返回
 * 是有意偏离，理由同 ReportService；跨切片稳定签名 pendingCount 供考核发布前置条件（E 切片）
 * 与成绩单摘要（I 切片）共用。
 */
public interface QuizReviewService {

    /** 某道填空题在全部已交答卷学生中的作答与评分状态（filter=all/pending/auto_zero/manual）。 */
    Map<String, Object> review(
            long assessmentId,
            long questionId,
            String filter,
            int page,
            int size,
            SessionPrincipal actor);

    /** 阅卷进度与发布条件。 */
    Map<String, Object> summary(long assessmentId, SessionPrincipal actor);

    /** 已交卷答题卡中尚无人工分的填空明细数；发布成绩的前置条件。 */
    int pendingCount(long assessmentId);

    /** 批量评分：整体一个事务，任一条版本冲突即回滚。 */
    IdempotentResponse<Map<String, Object>> grade(
            long assessmentId, Map<String, Object> request, SessionPrincipal actor, String key);

    /** 撤销某条人工评分，回退到自动分。 */
    IdempotentResponse<Map<String, Object>> revoke(
            long assessmentId,
            long sheetId,
            int position,
            Map<String, Object> request,
            SessionPrincipal actor,
            String key);
}
