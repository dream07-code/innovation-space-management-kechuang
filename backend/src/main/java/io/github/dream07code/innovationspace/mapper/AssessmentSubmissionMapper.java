package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentSubmission;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 提交查询。通用 CRUD 走 BaseMapper（行锁/状态 CAS 用 wrapper）；
 * 跨表视图（列表整行、可见性行、判题输入、逐测试点结果、错题本尝试行）写在本模块的 XML 里，
 * 口径与旧 JdbcTemplate 实现逐字一致。
 */
@Mapper
public interface AssessmentSubmissionMapper extends BaseMapper<AssessmentSubmission> {

    /** 提交列表/详情行：提交主体 + 判题汇总 + 成员姓名学号，一页整行（消除旧实现逐条回查的 N+1）。 */
    record SubmissionListRow(
            Long id,
            Long assessmentId,
            Long problemId,
            Long memberId,
            String memberName,
            String memberStudentNo,
            String language,
            String status,
            byte[] codeHash,
            Long version,
            LocalDateTime submittedAt,
            LocalDateTime judgedAt,
            String verdict,
            Integer passedTestCases,
            Integer totalTestCases,
            Integer timeMs,
            Integer memoryKb,
            String safeError) {}

    /** 可见性行：member_id + direction_id + language（code 接口也用 language）。 */
    record SubmissionDirectionRow(Long id, Long memberId, String language, Long directionId) {}

    /** 逐测试点结果行（批量取回后按提交分组）。 */
    record TestCaseResultRow(
            Long submissionId,
            Integer position,
            String verdict,
            Integer timeMs,
            Integer memoryKb,
            String safeError) {}

    /** 判题输入行：语言、状态、代码原文与题目的判题配置。 */
    record JudgeInputRow(
            String language,
            String status,
            Long problemId,
            String codeText,
            String judgeMode,
            String functionName,
            String parameterTypes,
            String returnType,
            Integer timeLimitMs) {}

    /** 按提交取正式测试点行（含判题模式与返回类型）。 */
    record TestCaseRow(Integer position, String input, String expectedOutput, String judgeMode, String returnType) {}

    /** 错题本尝试行：有判题结果的正式提交。 */
    record AttemptRow(
            Long problemId,
            Long submissionId,
            Long assessmentId,
            String language,
            LocalDateTime submittedAt,
            String verdict,
            Integer passedTestCases,
            Integer totalTestCases,
            String safeError) {}

    /** 提交分页：角色范围（学生本人/负责人所辖方向/管理员全量）与全部筛选全下推 SQL。 */
    Page<SubmissionListRow> selectSubmissionPage(
            Page<SubmissionListRow> page,
            @Param("role") String role,
            @Param("selfMemberId") Long selfMemberId,
            @Param("directions") List<Long> directions,
            @Param("assessmentId") Long assessmentId,
            @Param("problemId") Long problemId,
            @Param("memberId") Long memberId,
            @Param("status") String status,
            @Param("language") String language);

    /** 单条提交详情（联表口径与列表一致）。 */
    SubmissionListRow selectSubmissionDetail(@Param("id") long id);

    /** 可见性行（student/leader/admin 判定 + code 接口的语言字段）。 */
    SubmissionDirectionRow selectSubmissionDirection(@Param("id") long id);

    /** 逐测试点结果批量取回（按 submission_id、position 排序）。 */
    List<TestCaseResultRow> selectTestCaseResults(@Param("submissionIds") List<Long> submissionIds);

    /** 判题输入（提交 + 代码 + 题目判题配置）。 */
    JudgeInputRow selectJudgeInput(@Param("id") long id);

    /** 按提交取正式考核测试点（含判题模式与返回类型）。 */
    List<TestCaseRow> selectAssessmentTestCasesForSubmission(@Param("id") long id);

    /** 错题本：某学生全部有判题结果的提交（按题合并由服务层比时间）。 */
    List<AttemptRow> selectJudgedSubmissionsByMember(@Param("memberId") long memberId);
}
