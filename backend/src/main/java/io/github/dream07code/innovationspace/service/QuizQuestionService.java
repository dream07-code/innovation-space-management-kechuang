package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * 客观题库管理：仅学院管理员与方向负责人可用，学生一律 404。
 *
 * <p>校验矩阵与判分契约对齐（QuizGrader / 前端 quizImport）：单选=一个界内字母；
 * 多选=1–6 个去重字母（落库升序）；判断=布尔且无选项；填空=1–10 个非空备选答案。
 */
public interface QuizQuestionService {

    /** 新建客观题（幂等）：DRAFT 起步。 */
    IdempotentResponse<Map<String, Object>> create(
            Map<String, Object> request, SessionPrincipal actor, String key);

    /** 客观题详情（含参考答案与解析；学生 404，考试材料保密）。 */
    Map<String, Object> get(long id, SessionPrincipal actor);

    /** 客观题分页：挂题 id 精准回填、类型/状态/关键词过滤；默认不含 RETIRED。 */
    PageResult<Map<String, Object>> list(
            SessionPrincipal actor,
            int page,
            int size,
            String type,
            String status,
            String keyword,
            String ids);

    /** PATCH 修改：仅 DRAFT、type 不可变、PATCH 合并语义（缺省字段沿用现值）。 */
    Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor);

    /** 停用（幂等）：RETIRED 后不再能挂进新考核；已 RETIRED 重复调用按幂等返回。 */
    IdempotentResponse<Map<String, Object>> retire(
            long id, Map<String, Object> request, SessionPrincipal actor, String key);
}
