package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.ReportScoringTask;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 报告评分任务查询。通用 CRUD 走 BaseMapper；
 * worker 的领取 CAS（started_at COALESCE）、上下文联查、当前版本周期校验、
 * 租约回收与状态迁移写在本模块的 XML 里，口径与旧 JdbcTemplate 实现逐字一致。
 */
@Mapper
public interface ReportScoringTaskMapper extends BaseMapper<ReportScoringTask> {

    /** 任务上下文行：任务定位字段 + 报告归属成员。 */
    record TaskContextRow(long reportId, long reportVersionId, long memberId) {}

    /** 当前版本周期行：会员资格与报告的首次提交时间。 */
    record CycleRow(
            LocalDateTime firstSubmittedAt,
            LocalDateTime membershipStartedAt,
            String membershipStatus,
            String scoreStatus) {}

    /**
     * 把某学生的在途评分任务全部置 STALE（移出、恢复、清零积分时调用）：
     * 僵尸任务事后又把分加回来会造成口径不一致，必须在动积分的同时作废。
     */
    int markStaleForMember(
            @Param("memberId") long memberId,
            @Param("errorCode") String errorCode,
            @Param("at") LocalDateTime at);

    /** 领取 CAS：status=旧值 才能置 PROCESSING，started_at 只在首次写时间。 */
    int claimTask(
            @Param("taskId") long taskId,
            @Param("oldStatus") String oldStatus,
            @Param("now") LocalDateTime now);

    /** 任务上下文（任务 → 报告 → 成员）。 */
    TaskContextRow selectTaskContext(@Param("taskId") long taskId);

    /** 当前版本周期预检（不带 score_status，与旧实现的字段清单逐字一致）。 */
    CycleRow selectCurrentCycle(@Param("versionId") long versionId);

    /** 当前版本周期全字段校验（事务内用，含 score_status 的 MANUAL 检查）。 */
    CycleRow selectCurrentCycleWithScore(@Param("versionId") long versionId);

    /** 租约回收：超时未更新的 PROCESSING 按 attempt 转 RETRYING / REVIEW_REQUIRED。 */
    int recoverExpiredLeases(
            @Param("maxRetries") int maxRetries,
            @Param("now") LocalDateTime now,
            @Param("cutoff") LocalDateTime cutoff);

    /** 任务状态迁移：finished_at 只在首次写时间。 */
    int transitionTask(
            @Param("id") long id,
            @Param("state") String state,
            @Param("score") Integer score,
            @Param("reason") String reason,
            @Param("metadata") String metadata,
            @Param("now") LocalDateTime now);
}
