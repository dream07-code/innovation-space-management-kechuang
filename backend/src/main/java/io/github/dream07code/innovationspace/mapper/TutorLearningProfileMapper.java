package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.TutorLearningProfile;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 学习画像查询。通用 CRUD 走 BaseMapper；
 * 画像聚合输入（做题活动 UNION、已发布成绩均分、公开题库候选、练习计数）与
 * 快照 upsert 写在本模块的 XML 里，口径与旧 JdbcTemplate 实现逐字一致。
 */
@Mapper
public interface TutorLearningProfileMapper extends BaseMapper<TutorLearningProfile> {

    /** 做题活动行：题目 + 提交数（仅考核提交）+ 是否通过过 + 最近活动时间。 */
    record AttemptedRow(
            Long id,
            String title,
            String difficulty,
            String tags,
            Integer submissions,
            Integer accepted,
            LocalDateTime lastSubmittedAt) {}

    /** 公开题库候选行：id/标题/难度/标签。 */
    record CandidateRow(Long id, String title, String difficulty, String tags) {}

    /** 本人有判题结论的做题活动（考核提交 + 题库练习合并，一题一行）。 */
    List<AttemptedRow> selectAttemptedProblems(@Param("memberId") long memberId);

    /** 题库练习判题次数（单独统计，不计入提交数）。 */
    int selectPracticeAttemptCount(@Param("memberId") long memberId);

    /** 已发布成绩按考核汇总后的平均分；无已发布成绩时返回 null，不按 0 分算。 */
    Integer selectAveragePublishedScore(
            @Param("memberId") long memberId, @Param("memberId2") long memberId2);

    /** 本人可见的公开题库候选题（公共题 + 本人 AI 专属题），按 id 升序取前 limit 个。 */
    List<CandidateRow> selectPublishedProblems(
            @Param("memberId") long memberId, @Param("limit") int limit);

    /** 覆盖写入本人画像快照（member_id 唯一键，ON DUPLICATE KEY UPDATE 原位覆盖）。 */
    int upsertProfile(
            @Param("memberId") long memberId,
            @Param("attemptedProblems") int attemptedProblems,
            @Param("passedProblems") int passedProblems,
            @Param("passRate") int passRate,
            @Param("submissionCount") int submissionCount,
            @Param("averageScore") Integer averageScore,
            @Param("lastSubmittedAt") LocalDateTime lastSubmittedAt,
            @Param("weakPoints") String weakPoints,
            @Param("recommendations") String recommendations,
            @Param("snapshotAt") LocalDateTime snapshotAt);
}
