package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * OJ 提交：学生提交代码、判题状态与结果、代码原文查看。
 *
 * <p>响应是 JSON 文档（judgeResult/testCaseResults 按状态拼装），接口保持 Map 返回
 * 是有意偏离，理由同 ReportService；get 供 I 切片成绩单/助教复用，迁完 I 后再评估 VO 化。
 */
public interface AssessmentSubmissionService {

    /** 提交代码（幂等）：仅 PUBLISHED 窗口内、方向相符的 PROGRAM 条目；入队判题由 worker 消费。 */
    IdempotentResponse<Map<String, Object>> create(
            long assessmentId, Map<String, Object> request, SessionPrincipal actor, String key);

    /** 提交详情：判题汇总 + 逐测试点结果 + 参考测试点。 */
    Map<String, Object> get(long id, SessionPrincipal actor);

    /** 代码原文：非本人查看写审计（SUBMISSION_CODE_VIEWED）。 */
    Map<String, Object> code(long id, SessionPrincipal actor);

    /**
     * 提交记录分页查询，按提交时间倒序（同一时间按 id 倒序），保证多次打开顺序一致。
     *
     * <p>status 与 language 都在 SQL 里过滤，避免只筛当前页。
     */
    PageResult<Map<String, Object>> list(
            SessionPrincipal actor,
            int page,
            int size,
            String assessmentValue,
            String problemValue,
            String memberValue,
            String status,
            String language);
}
