package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.PointLedger;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 积分流水。insert 与简单统计走 BaseMapper；分页列表、冲正候选与 SUM 聚合写在本模块的 XML 里。
 * eventKey 唯一键是幂等的事实来源，重复插入捕获 DuplicateKeyException 即视为已入账。
 */
@Mapper
public interface PointLedgerMapper extends BaseMapper<PointLedger> {

    /** 流水页条目：联报告与报告版本补展示字段（无关联时按日报/版本 1 兜底）。 */
    record LedgerRow(
            Long id,
            Long memberId,
            String reportType,
            Long reportId,
            Integer reportVersion,
            Integer delta,
            String source,
            LocalDateTime businessEffectiveAt,
            LocalDateTime recordedAt,
            String ruleVersion) {}

    /** 待冲正流水：未冲正且 delta≠0，冲正时按这些行逐条写入 REVERSAL。 */
    record ReversalCandidate(
            Long id,
            Long reportId,
            Long reportVersionId,
            Integer delta,
            LocalDateTime businessEffectiveAt) {}

    Page<LedgerRow> selectLedgerPage(
            Page<LedgerRow> page,
            @Param("memberId") long memberId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc);

    List<ReversalCandidate> selectReversalCandidates(@Param("memberId") long memberId);

    /** COALESCE(SUM(delta),0)；窗口为 null 表示不筛时间。 */
    long sumDelta(
            @Param("memberId") long memberId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc);
}
