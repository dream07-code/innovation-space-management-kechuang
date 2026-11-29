package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheetItem;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 答卷明细查询。通用 CRUD 走 BaseMapper（复合主键 sheet_id+position 的行定位用 wrapper 条件）；
 * 阅卷视图（某题全部已交答卷的作答与评分状态、进度计数、填空题清单）写在本模块的 XML 里。
 */
@Mapper
public interface AssessmentAnswerSheetItemMapper extends BaseMapper<AssessmentAnswerSheetItem> {

    /** 阅卷问题行：考核条目 + 填空题题干/参考答案/解析。 */
    record ReviewQuestionRow(
            Integer position,
            Integer score,
            Long questionId,
            String stem,
            String answer,
            String analysis,
            String type) {}

    /** 阅卷列表行：已交答卷 + 该 position 的明细（LEFT JOIN，未作答时明细列为空）。 */
    record ReviewRow(
            Long sheetId,
            Long memberId,
            String memberName,
            String studentNo,
            Long detailSheetId,
            String answer,
            Integer autoAwarded,
            Integer awarded,
            Integer manualScore,
            String reviewComment,
            LocalDateTime reviewedAt,
            Long version) {}

    /** 填空题清单行：阅卷页进度面板一次下发，避免逐题回查题库。 */
    record FillBlankQuestionRow(
            Integer position,
            Integer score,
            Long questionId,
            String stem,
            String answer,
            String analysis) {}

    /** position/score 对：人工评分上限校验用。 */
    record PositionScoreRow(Integer position, Integer score) {}

    /** 某客观题在考核条目里的位置与题目数据；仅接受 FILL_BLANK（服务层校验）。 */
    ReviewQuestionRow selectReviewQuestion(
            @Param("assessmentId") long assessmentId, @Param("questionId") long questionId);

    /** 阅卷分页：filter 口径（all/pending/auto_zero/manual）全下推 SQL。 */
    Page<ReviewRow> selectReviewPage(
            Page<ReviewRow> page,
            @Param("position") int position,
            @Param("assessmentId") long assessmentId,
            @Param("filter") String filter);

    /** 已交答卷数（进度分母）。 */
    int countSubmittedSheets(@Param("assessmentId") long assessmentId);

    /** 某题已人工评分的明细数（该题进度）。 */
    int countGradedForPosition(
            @Param("position") int position, @Param("assessmentId") long assessmentId);

    /** 全场已交答卷中仍无人工分的填空明细数；发布成绩的前置条件。 */
    int pendingFillBlankCount(@Param("assessmentId") long assessmentId);

    /** 全场已交答卷中已人工评分的填空明细数（summary 用）。 */
    int countGradedFillBlankItems(@Param("assessmentId") long assessmentId);

    /** 本场全部填空题（含题干与参考答案）。 */
    List<FillBlankQuestionRow> selectFillBlankQuestions(@Param("assessmentId") long assessmentId);

    /** 本场全部填空题的 position/score（评分上限）。 */
    List<PositionScoreRow> selectFillBlankScores(@Param("assessmentId") long assessmentId);
}
