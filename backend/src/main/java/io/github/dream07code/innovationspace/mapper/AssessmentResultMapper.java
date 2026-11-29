package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentResult;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 考核成绩查询。通用 CRUD 走 BaseMapper；
 * 成绩明细联表、按成员汇总的窗口查询（每人每题取最后一次提交）、积分结算 totals、
 * 判题 upsert 与评分刷新写在本模块的 XML 里，口径与旧实现逐字一致。
 */
@Mapper
public interface AssessmentResultMapper extends BaseMapper<AssessmentResult> {

    /** 成绩明细行：成绩主体 + 提交定位字段 + 成员姓名学号。 */
    record ResultDetailRow(
            Long submissionId,
            Long assessmentId,
            Long problemId,
            Long memberId,
            String memberName,
            String memberStudentNo,
            String technicalVerdict,
            Integer passedTestCases,
            Integer totalTestCases,
            Integer timeMs,
            Integer memoryKb,
            Integer autoScore,
            Integer humanScore,
            Integer finalScore,
            String scoreSource,
            String resultStatus,
            LocalDateTime publishedAt) {}

    /** 条目聚合：题数与满分（混合条目表）。 */
    record ItemAggRow(Integer itemCount, Integer maxScore) {}

    /** 按成员的已判分客观题明细数。 */
    record GradedQuizCountRow(Long memberId, Integer gradedQuiz) {}

    /** 按成员汇总行：程序题最后一次提交 + 答题卡快照。 */
    record MemberScoreRow(
            Long memberId,
            String memberName,
            String studentNo,
            Long answered,
            Long completed,
            Long programScore,
            String sheetAnswers,
            Integer sheetScore,
            String sheetStatus,
            LocalDateTime sheetSubmittedAt,
            LocalDateTime lastProgramAt) {}

    /** 积分结算 totals 行：每人最终总分（最新提交 final_score 之和 + 答题卡 total_score）。 */
    record MemberTotalRow(Long memberId, long total) {}

    /** 成绩明细分页的 submission_id（按提交时间倒序）。 */
    Page<Long> selectResultSubmissionIds(
            Page<Long> page,
            @Param("assessmentId") long assessmentId,
            @Param("memberId") Long memberId);

    /** 单条成绩明细（联提交与成员）。 */
    ResultDetailRow selectResultDetail(@Param("submissionId") long submissionId);

    /** 条目聚合（题数与满分）。 */
    ItemAggRow selectItemAggregate(@Param("assessmentId") long assessmentId);

    /** 已判分客观题明细数按成员分组。 */
    List<GradedQuizCountRow> selectGradedQuizCounts(@Param("assessmentId") long assessmentId);

    /** 按成员汇总分页（窗口查询：每人每题取最后一次提交；LIMIT/OFFSET 显式传参，计数单独查）。 */
    List<MemberScoreRow> selectMemberScoreRows(
            @Param("assessmentId") long assessmentId,
            @Param("directionId") long directionId,
            @Param("selfMemberId") Long selfMemberId,
            @Param("size") int size,
            @Param("offset") int offset);

    /** 汇总分页的总人数（member 口径与明细查询一致）。 */
    long countScoreMembers(
            @Param("directionId") long directionId, @Param("selfMemberId") Long selfMemberId);

    /** 积分结算：每人的最终总分（与结果页 totalScore 同口径）。 */
    List<MemberTotalRow> selectMemberTotals(
            @Param("assessmentId") long assessmentId, @Param("directionId") long directionId);

    /** 该提交对应考核条目（PROGRAM）的分值；无行时返回空列表（服务层按 100 兜底）。 */
    List<Integer> selectProgramItemScores(@Param("submissionId") long submissionId);

    /**
     * 判题汇总 upsert（PENDING 初写）：oj/assessment_result 对 submission_id 有唯一键，
     * 旧实现依赖 ON DUPLICATE KEY UPDATE，不能用 BaseMapper.insert 替代。
     */
    int upsertPendingResult(
            @Param("submissionId") long submissionId,
            @Param("verdict") String verdict,
            @Param("passedTestCases") int passedTestCases,
            @Param("totalTestCases") int totalTestCases,
            @Param("timeMs") int timeMs,
            @Param("memoryKb") int memoryKb,
            @Param("resultStatus") String resultStatus,
            @Param("now") LocalDateTime now);

    /** 判题队列不可用时的合成结果 upsert（score_source 强制回 PENDING，与旧实现一致）。 */
    int upsertUnavailableResult(
            @Param("submissionId") long submissionId,
            @Param("totalTestCases") int totalTestCases,
            @Param("now") LocalDateTime now);

    /** 评分刷新（published_at 只在首次写时间；updated=0 由服务层转 insert）。 */
    int refreshResultRow(
            @Param("submissionId") long submissionId,
            @Param("verdict") String verdict,
            @Param("passedTestCases") int passedTestCases,
            @Param("totalTestCases") int totalTestCases,
            @Param("timeMs") int timeMs,
            @Param("memoryKb") int memoryKb,
            @Param("autoScore") Integer autoScore,
            @Param("humanScore") Integer humanScore,
            @Param("finalScore") Integer finalScore,
            @Param("scoreSource") String scoreSource,
            @Param("resultStatus") String resultStatus,
            @Param("now") LocalDateTime now);
}
