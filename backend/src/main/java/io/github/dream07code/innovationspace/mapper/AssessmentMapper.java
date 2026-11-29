package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.Assessment;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 考核查询。通用 CRUD 走 BaseMapper（行锁用 wrapper.last("FOR UPDATE")）；
 * 分页整行（含方向名，消除旧实现逐条回查的 N+1）、学生可见性 EXISTS 口径、
 * 条目批量取回写在本模块的 XML 里，口径与旧实现逐字一致。
 */
@Mapper
public interface AssessmentMapper extends BaseMapper<Assessment> {

    /** 考核列表/详情行：考核主体 + 方向名（列表展示避免逐条回查方向表）。 */
    record AssessmentListRow(
            Long id,
            String title,
            String description,
            Long directionId,
            String directionName,
            String status,
            Boolean pointsEnabled,
            LocalDateTime resultsPublishedAt,
            LocalDateTime startAt,
            LocalDateTime endAt,
            String allowedLanguages,
            Long version,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {}

    /** 条目行：position/item_type/引用 id（problem 优先）/分值。 */
    record ItemRow(
            Long assessmentId, Integer position, String itemType, Long refId, Integer score) {}

    /**
     * 考核分页：角色范围（管理员全量/负责人所辖方向/学生本方向 PUBLISHED 或本人参加过）
     * 与 directionId/status 过滤全下推 SQL。
     */
    Page<AssessmentListRow> selectAssessmentPage(
            Page<AssessmentListRow> page,
            @Param("role") String role,
            @Param("selfDirectionId") Long selfDirectionId,
            @Param("selfMemberId") Long selfMemberId,
            @Param("directions") List<Long> directions,
            @Param("directionId") Long directionId,
            @Param("status") String status);

    /** 单条考核详情（联表口径与列表一致）。 */
    AssessmentListRow selectAssessmentDetail(@Param("id") long id);

    /** 多场考核的条目批量取回（列表页一页一次，消除逐条回查 N+1），按 assessment_id、position 排序。 */
    List<ItemRow> selectItemRows(@Param("assessmentIds") List<Long> assessmentIds);
}
