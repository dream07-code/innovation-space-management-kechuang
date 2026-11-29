package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentResultMapper;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentEvaluationService;
import io.github.dream07code.innovationspace.service.AssessmentResultService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 考核成绩实现：逐提交明细与按成员汇总。
 *
 * <p>明细列表沿用「先刷新再展示」的旧口径（每行先 refreshResult 保证最新，再联表取整行）；
 * 汇总页的窗口查询（每人每题取最后一次提交）整条下沉 SQL。
 */
@Service
public class AssessmentResultServiceImpl implements AssessmentResultService {

    private final AssessmentResultMapper results;
    private final AssessmentMapper assessments;
    private final AssessmentEvaluationService evaluations;

    public AssessmentResultServiceImpl(
            AssessmentResultMapper results,
            AssessmentMapper assessments,
            AssessmentEvaluationService evaluations) {
        this.results = results;
        this.assessments = assessments;
        this.evaluations = evaluations;
    }

    @Override
    public PageResult<Map<String, Object>> list(
            long assessmentId, SessionPrincipal actor, int page, int size, Long memberId) {
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        var assessment = requireReadable(assessmentId, actor);
        boolean hideScores = "STUDENT".equals(actor.role()) && !published(assessment);
        // 学生强制只看本人；管理员/负责人按成员看明细时使用。
        Long memberFilter = "STUDENT".equals(actor.role()) ? actor.memberId() : memberId;
        var ids =
                results.selectResultSubmissionIds(Page.of(page, size), assessmentId, memberFilter);
        var items = new ArrayList<Map<String, Object>>();
        for (Long id : ids.getRecords()) {
            items.add(result(id, hideScores));
        }
        return PageResult.of(items, page, size, ids.getTotal());
    }

    @Override
    public Map<String, Object> memberScores(
            long assessmentId, SessionPrincipal actor, int page, int size) {
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        var assessment = requireReadable(assessmentId, actor);
        long directionId = assessment.getDirectionId();
        boolean published = published(assessment);
        boolean hideScores = "STUDENT".equals(actor.role()) && !published;

        // 条目口径：题数与满分直接来自混合条目表（程序题+客观题）。
        var itemAgg = results.selectItemAggregate(assessmentId);
        int itemCount = itemAgg == null || itemAgg.itemCount() == null ? 0 : itemAgg.itemCount();
        int maxScore = itemAgg == null || itemAgg.maxScore() == null ? 0 : itemAgg.maxScore();

        // 已判分客观题明细数（按成员），供 completedCount 用。
        var gradedQuizByMember = new HashMap<Long, Integer>();
        for (var row : results.selectGradedQuizCounts(assessmentId)) {
            gradedQuizByMember.put(row.memberId(), row.gradedQuiz());
        }

        Long selfMemberId = "STUDENT".equals(actor.role()) ? actor.memberId() : null;
        var rows =
                results.selectMemberScoreRows(
                        assessmentId, directionId, selfMemberId, size, (page - 1) * size);
        var items = new ArrayList<Map<String, Object>>();
        for (var row : rows) {
            int answeredPrograms = row.answered() == null ? 0 : row.answered().intValue();
            int completedPrograms = row.completed() == null ? 0 : row.completed().intValue();
            int programScore = row.programScore() == null ? 0 : row.programScore().intValue();
            Integer sheetScore = row.sheetScore();
            int sheetAnswered = countAnswers(row.sheetAnswers());
            int gradedQuiz = gradedQuizByMember.getOrDefault(row.memberId(), 0);
            int answered = answeredPrograms + sheetAnswered;
            int completed = completedPrograms + gradedQuiz;
            Integer totalScore = hideScores ? null : programScore + (sheetScore == null ? 0 : sheetScore);
            var out = new LinkedHashMap<String, Object>();
            out.put("memberId", String.valueOf(row.memberId()));
            out.put("memberName", row.memberName());
            out.put("memberStudentNo", row.studentNo());
            out.put("itemCount", itemCount);
            out.put("answeredCount", answered);
            out.put("completedCount", completed);
            out.put("pendingCount", Math.max(0, answered - completed));
            out.put("totalScore", totalScore);
            out.put("maxScore", maxScore);
            // 客观题按「交卷统一判」设计：草稿/未作答时 sheetScore 为空，结果页据
            // sheetStatus 显示「未交卷」而不是把没有的分数误报成待人工评分。
            out.put("sheetStatus", row.sheetStatus() == null ? "NONE" : row.sheetStatus());
            out.put("sheetScore", hideScores ? null : sheetScore);
            // 得分率 = round(total×100/满分)；分值制下"每题平均分"已无直观意义。
            out.put(
                    "scoreRate",
                    hideScores || maxScore <= 0
                            ? null
                            : (int) Math.round(totalScore * 100.0 / maxScore));
            Instant sheetAt = toInstant(row.sheetSubmittedAt());
            Instant programAt = toInstant(row.lastProgramAt());
            Instant lastAt =
                    sheetAt != null && (programAt == null || sheetAt.isAfter(programAt))
                            ? sheetAt
                            : programAt;
            out.put("lastSubmittedAt", lastAt == null ? null : time(lastAt));
            items.add(out);
        }
        long total = results.countScoreMembers(directionId, selfMemberId);
        var result = new LinkedHashMap<String, Object>();
        result.put("items", items);
        result.put("page", page);
        result.put("size", size);
        result.put("total", total);
        result.put("resultsPublished", published);
        return result;
    }

    private Map<String, Object> result(long submissionId, boolean hideScores) {
        evaluations.refreshResult(submissionId);
        var row = results.selectResultDetail(submissionId);
        if (row == null) {
            throw notFound();
        }
        var out = new LinkedHashMap<String, Object>();
        out.put("assessmentId", String.valueOf(row.assessmentId()));
        out.put("submissionId", String.valueOf(row.submissionId()));
        out.put("problemId", String.valueOf(row.problemId()));
        out.put("memberId", String.valueOf(row.memberId()));
        out.put("memberName", row.memberName());
        out.put("memberStudentNo", row.memberStudentNo());
        out.put("technicalVerdict", row.technicalVerdict());
        out.put("passedTestCases", row.passedTestCases());
        out.put("totalTestCases", row.totalTestCases());
        out.put("timeMs", row.timeMs());
        out.put("memoryKb", row.memoryKb());
        out.put("autoScore", hideScores ? null : row.autoScore());
        out.put("humanScore", hideScores ? null : row.humanScore());
        out.put("finalScore", hideScores ? null : row.finalScore());
        out.put("scoreSource", row.scoreSource());
        out.put("resultStatus", row.resultStatus());
        out.put("publishedAt", row.publishedAt() == null ? null : time(row.publishedAt()));
        return out;
    }

    // ---- 访问控制与口径 --------------------------------------------------

    /** 校验当前账号能看这场考核的成绩，返回考核实体。 */
    private Assessment requireReadable(long assessmentId, SessionPrincipal actor) {
        var assessment = assessments.selectById(assessmentId);
        if (assessment == null) {
            throw notFound();
        }
        long directionId = assessment.getDirectionId();
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return assessment;
        }
        if ("DIRECTION_LEADER".equals(actor.role())) {
            if (!actor.managedDirectionIds().contains(directionId)) {
                throw notFound();
            }
            return assessment;
        }
        if ("STUDENT".equals(actor.role()) && actor.memberId() != null) {
            return assessment;
        }
        throw forbidden();
    }

    /** 成绩是否已发布；未发布时学生不下发分数（与 memberScores 同一口径）。 */
    private static boolean published(Assessment assessment) {
        return assessment.getResultsPublishedAt() != null;
    }

    /** 答题卡 answers JSON 里非空答案的条数（未答不算）。 */
    private static int countAnswers(String answersJson) {
        if (answersJson == null) {
            return 0;
        }
        try {
            var raw =
                    tools.jackson.databind.json.JsonMapper.builder()
                            .build()
                            .readValue(answersJson, Map.class);
            int count = 0;
            for (var value : raw.values()) {
                if (value == null) {
                    continue;
                }
                if (value instanceof String text && text.isBlank()) {
                    continue;
                }
                count++;
            }
            return count;
        } catch (RuntimeException error) {
            return 0;
        }
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    private static String time(Instant value) {
        return value.atZone(ZoneId.of("Asia/Shanghai")).toOffsetDateTime().toString();
    }

    private static String time(LocalDateTime value) {
        return time(value.toInstant(ZoneOffset.UTC));
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }

    private static ApiException notFound() {
        return new ApiException(404, ErrorCode.NOT_FOUND);
    }

    private static ApiException forbidden() {
        return new ApiException(403, ErrorCode.FORBIDDEN);
    }
}
