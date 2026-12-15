package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 题库查询。通用 CRUD 走 BaseMapper（行锁用 wrapper.last("FOR UPDATE")）；
 * 列表的条件过滤（学生可见性、关键词、二元组模糊回退、挂题 id 过滤）与发布联动、
 * 推荐题查询写在本模块的 XML 里。
 */
@Mapper
public interface AssessmentProblemMapper extends BaseMapper<AssessmentProblem> {

    /**
     * 题库分页：一页整行一次查出（列表条目与详情同构，不再逐题回查）。
     *
     * @param studentMode 学生视角：只看已发布 + 本人 AI 专属题（mine=true 时只看本人）
     * @param status      管理视角的状态过滤；学生视角忽略（固定 PUBLISHED）
     */
    Page<AssessmentProblem> selectProblemPage(
            Page<AssessmentProblem> page,
            @Param("studentMode") boolean studentMode,
            @Param("mine") boolean mine,
            @Param("memberId") Long memberId,
            @Param("status") String status,
            @Param("difficulty") String difficulty,
            @Param("ids") List<Long> ids,
            @Param("terms") List<String> terms);

    /** 发布考核时要连带发布的挂题 DRAFT 编程题 id（按条目 position 排序，审计逐题写入）。 */
    List<Long> selectDraftProblemIdsByAssessment(@Param("assessmentId") long assessmentId);

    /** 发布考核时把挂着的 DRAFT 编程题置为 PUBLISHED，返回更新数。 */
    int publishDraftProblemsByAssessment(
            @Param("assessmentId") long assessmentId, @Param("now") LocalDateTime now);

    /** 推荐下一题行：id/标题/难度（批改报告的推荐块用）。 */
    record NextProblemRow(Long id, String title, String difficulty) {}

    /** 同考核内同难度的下一道公开题（按条目顺序优先）。 */
    NextProblemRow selectNextProblemInAssessment(
            @Param("assessmentId") long assessmentId,
            @Param("difficulty") String difficulty,
            @Param("excludeProblemId") long excludeProblemId);

    /**
     * 全题库同难度的下一道公开题（按 id 升序）。
     *
     * <p>只推给该学生可见的题：公共题（owner 为空）或本人的 AI 专属题，
     * 避免把别的学生的专属题推出去、点进去却 404。
     */
    NextProblemRow selectNextProblemByDifficulty(
            @Param("difficulty") String difficulty,
            @Param("excludeProblemId") long excludeProblemId,
            @Param("viewerMemberId") Long viewerMemberId);
}
