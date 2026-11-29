package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * 考核成绩（编程题部分）：逐提交明细与按成员汇总。
 *
 * <p>响应是 JSON 文档（hideScores 口径按角色与发布状态裁剪分数），接口保持 Map 返回
 * 是有意偏离，理由同 ReportService。
 */
public interface AssessmentResultService {

    /** 按提交平铺的成绩（一次提交一行）；memberId 非空时只看这个成员。 */
    PageResult<Map<String, Object>> list(
            long assessmentId, SessionPrincipal actor, int page, int size, Long memberId);

    /**
     * 按成员汇总的成绩：每人一行，同一题目多次提交以最后一次为准。
     *
     * <p>总分是该成员各题最终分之和，平均分按考核题目总数计算（未提交的题按 0 分），
     * 便于直接横向比较同一场考核里的成员。
     */
    Map<String, Object> memberScores(long assessmentId, SessionPrincipal actor, int page, int size);
}
