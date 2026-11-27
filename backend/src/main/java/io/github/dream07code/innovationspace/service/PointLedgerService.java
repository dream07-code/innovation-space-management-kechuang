package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.dto.MonthFilter;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.PointEntryVO;
import io.github.dream07code.innovationspace.vo.PointsSummaryVO;
import java.time.Instant;

/**
 * 积分流水。appendIfAbsent 是跨模块的写入入口（报告评分、考核奖励都从这里入账），
 * 签名保持稳定；eventKey 唯一键是幂等的事实来源，重复入账按已入账处理。
 */
public interface PointLedgerService {

    long total(long memberId);

    long total(long memberId, MonthFilter month);

    PointsSummaryVO summary(long memberId, String monthValue);

    PageResult<PointEntryVO> ledger(
            SessionPrincipal principal, Long requestedMember, String monthValue, int page, int size);

    /** 关联报告的流水（日报/周报积分）。 */
    void appendIfAbsent(
            long memberId,
            long reportId,
            long reportVersionId,
            int delta,
            String source,
            String eventKey,
            Instant effectiveAt);

    /** 无关联报告的流水（如考核奖励）：report_id/report_version_id 写 NULL。 */
    void appendIfAbsent(long memberId, int delta, String source, String eventKey, Instant effectiveAt);

    int reverseNonZeroEntries(long memberId, String ruleVersion, Instant recordedAt);

    int sourceNet(long memberId, String source);

    int sourceNet(long memberId, Long reportId, String source);
}
