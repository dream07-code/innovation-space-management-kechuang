package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * 考核管理：建卷（混合条目）、发布/关闭状态机、成绩发布与积分结算联动。
 *
 * <p>响应是 JSON 文档（items/problemIds 派生字段），接口保持 Map 返回是有意偏离，
 * 理由同 ReportService；跨切片稳定签名 closeExpiredAssessments（截止扫描调度）、
 * submitAllDrafts / pendingCount（G 切片）、settle（H 切片）在状态机内联动。
 */
public interface AssessmentService {

    /** 建卷（幂等）：DRAFT 起步，条目 type+refId 去重、引用必须存在且未停用、分值 1–100。 */
    IdempotentResponse<Map<String, Object>> create(
            Map<String, Object> request, SessionPrincipal actor, String key);

    /** 考核详情：条目清单 + 方向名；学生按可见性口径 404。 */
    Map<String, Object> get(long id, SessionPrincipal actor);

    /**
     * 考核分页：管理员全量、负责人所辖方向；学生看本方向 PUBLISHED 或本人参加过的
     * 历史考核（有程序题提交或答题卡），发布成绩后能回来看分数。
     */
    PageResult<Map<String, Object>> list(
            SessionPrincipal actor, int page, int size, String status, String directionValue);

    /** PATCH 修改：仅 DRAFT、乐观锁 version、字段白名单、items 整体替换。 */
    Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor);

    /** 发布/关闭命令（幂等）：DRAFT→PUBLISHED→CLOSED 状态机；关闭联动补交全部草稿答卷。 */
    IdempotentResponse<Map<String, Object>> command(
            long id, Map<String, Object> request, SessionPrincipal actor, String key, String action);

    /** 到期自动关闭：PUBLISHED 且 end_at 已过的考核置为 CLOSED，返回处理数（调度器入口）。 */
    int closeExpiredAssessments();

    /** 发布成绩（幂等）：阅卷完成后手动触发，联动结算考核积分。 */
    IdempotentResponse<Map<String, Object>> publishResults(
            long id, Map<String, Object> request, SessionPrincipal actor, String key);
}
