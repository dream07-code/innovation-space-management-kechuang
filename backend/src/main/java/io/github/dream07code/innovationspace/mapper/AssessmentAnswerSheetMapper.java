package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheet;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 答卷查询。通用 CRUD 走 BaseMapper（行锁用 wrapper.last("FOR UPDATE")）；
 * 跨表视图（组卷条目、判分题干、逐生列表、过期草稿扫描、总分重算）写在本模块的 XML 里，
 * 口径与旧 JdbcTemplate 实现逐字一致。
 */
@Mapper
public interface AssessmentAnswerSheetMapper extends BaseMapper<AssessmentAnswerSheet> {

    /** 组卷条目行：考核条目 + 客观题题干/选项/标签 + 编程题标题/难度，按 position 排序。 */
    record PaperItemRow(
            Integer position,
            String itemType,
            Long problemId,
            Long questionId,
            Integer score,
            String quizType,
            String stem,
            String options,
            String tags,
            String title,
            String difficulty) {}

    /** 判分输入行：客观题条目的题干答案字段（quiz_type/options/answer）。 */
    record QuizItemRow(
            Integer position,
            Long questionId,
            Integer score,
            String quizType,
            String options,
            String answer) {}

    /** 逐生答卷列表行：答卷主体 + 成员姓名（列表展示避免逐条回查成员表）。 */
    record SheetSummaryRow(
            Long id,
            Long memberId,
            String memberName,
            String status,
            String answers,
            Integer totalScore,
            LocalDateTime submittedAt) {}

    /** 过期草稿扫描行：调度器补交窗口已结束考核的 DRAFT 答卷。 */
    record ExpiredDraftRow(Long sheetId, Long assessmentId, Long memberId) {}

    /** 明细行：答卷卡明细 + 客观题正确答案/解析（揭示口径由服务层裁剪）。 */
    record DetailItemRow(
            Integer position,
            String answer,
            Integer correct,
            Integer awarded,
            Integer autoAwarded,
            Integer manualScore,
            String reviewComment,
            LocalDateTime reviewedAt,
            String correctAnswer,
            String analysis) {}

    /** 组卷条目（含题目数据），paper 一次查出不再逐条回查题库。 */
    List<PaperItemRow> selectPaperItems(@Param("assessmentId") long assessmentId);

    /** 客观题判分输入（item_type='QUIZ'），交卷判分用。 */
    List<QuizItemRow> selectQuizItems(@Param("assessmentId") long assessmentId);

    /** 逐生答卷分页：按成员过滤、按 member_id 排序，一页整行。 */
    Page<SheetSummaryRow> selectSheetPage(
            Page<SheetSummaryRow> page,
            @Param("assessmentId") long assessmentId,
            @Param("memberId") Long memberId);

    /** 窗口已结束考核的全部 DRAFT 答卷（调度器补交）。 */
    List<ExpiredDraftRow> selectExpiredDraftRows(@Param("now") LocalDateTime now);

    /** 明细 + 正确答案/解析联查，按 position 排序。 */
    List<DetailItemRow> selectDetailItems(@Param("sheetId") long sheetId);

    /** 总分重算：SUM(awarded) 回写 total_score（口径与旧实现一致，行锁由服务层先加）。 */
    int recomputeTotal(@Param("sheetId") long sheetId);
}
