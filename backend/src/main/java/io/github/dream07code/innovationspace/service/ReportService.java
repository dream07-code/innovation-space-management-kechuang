package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.enums.ReportType;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.util.Map;

/**
 * 日报/周报。报告内容是 JSON 文档（content_json），响应里扁平合并到顶层——
 * 这是文档型数据，不像普通 CRUD 那样适合 record VO；接口签名保持 Map
 * 是有意的偏离，日报与周报的字段集不同（learningContent vs summary 等），
 * 做成 record 会产生 20+ 个 nullable 字段反而更脆弱。
 *
 * <p>create/submit 走幂等键；update 走版本乐观锁；积分结算与 AI 评分在提交/更新时触发。
 */
public interface ReportService {

    /** 建草稿（学生本人）；type 由控制器按路径决定（/daily-reports → DAILY）。 */
    IdempotentResponse<Map<String, Object>> create(
            ReportType type, Map<String, Object> content, SessionPrincipal principal, String key);

    /** 提交草稿：校验内容完整性 → 加保底积分 → 入 AI 评分队列。 */
    IdempotentResponse<Map<String, Object>> submit(
            long id, long version, SessionPrincipal principal, String key);

    /** 合并 PATCH：草稿直接改，已提交的生成新版本重新入 AI 队列。 */
    Map<String, Object> update(long id, Map<String, Object> content, SessionPrincipal principal, ReportType type);

    /** 详情（含 content 扁平字段 + 成员姓名/学号 + 积分合计）。 */
    Map<String, Object> get(long id, SessionPrincipal principal);

    /** 分页列表：按角色范围过滤（管理员全部已提交 / 负责人所辖+本人 / 学生本人）。 */
    PageResult<Map<String, Object>> list(
            ReportType type, SessionPrincipal principal, int page, int size,
            Long memberId, Long directionId, String fromDate, String toDate, String status, String scoreStatus);

    /** 人工评分（管理员/负责人 1–3 分）：写入 MANUAL 后迟到 AI 结果不覆盖。 */
    Map<String, Object> manualScore(
            long id, Map<String, Object> request, SessionPrincipal principal, ReportType type);
}
