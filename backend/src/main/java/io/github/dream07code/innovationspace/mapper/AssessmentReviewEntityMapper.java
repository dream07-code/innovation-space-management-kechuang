package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentReviewEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 人工评阅查询。通用 CRUD 走 BaseMapper；评阅列表（联成员/评阅人显示名）、
 * 下一版本号计算与 ON DUPLICATE KEY upsert 写在本模块的 XML 里，口径与旧实现逐字一致。
 */
@Mapper
public interface AssessmentReviewEntityMapper extends BaseMapper<AssessmentReviewEntity> {

    /** 评阅行：评阅主体 + 被评学生姓名/学号 + 评阅人显示名。 */
    record ReviewRow(
            Long id,
            Long submissionId,
            Long memberId,
            String memberName,
            String memberStudentNo,
            Long reviewerId,
            String reviewerName,
            Integer score,
            String comment,
            String status,
            Long version,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {}

    /** 评阅分页：按 version 倒序，一页整行（消除旧实现逐版本回查的 N+1）。 */
    Page<ReviewRow> selectReviewPage(
            Page<ReviewRow> page, @Param("submissionId") long submissionId);

    /** 单条评阅（联表口径与列表一致），create 的响应装配用。 */
    ReviewRow selectReviewRow(
            @Param("submissionId") long submissionId, @Param("version") long version);

    /** 下一评阅版本号：COALESCE(MAX(version),0)+1，提交版本互斥由服务层校验。 */
    int selectNextVersion(@Param("submissionId") long submissionId);

    /**
     * upsert：assessment_review 对 submission_id 有唯一键，旧实现依赖
     * ON DUPLICATE KEY UPDATE 原子落库，改写为 BaseMapper.insert 会变成
     * DuplicateKeyException 异常路径，必须保留 upsert 语句。
     */
    int insertReview(
            @Param("submissionId") long submissionId,
            @Param("memberId") long memberId,
            @Param("reviewerId") long reviewerId,
            @Param("score") int score,
            @Param("comment") String comment,
            @Param("version") long version,
            @Param("now") LocalDateTime now);
}
