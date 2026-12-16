package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.entity.AssessmentItem;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import io.github.dream07code.innovationspace.entity.AssessmentSubmission;
import io.github.dream07code.innovationspace.entity.AssessmentSubmissionCode;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.entity.OjTestCaseResult;
import io.github.dream07code.innovationspace.judge.AssessmentJudgeWorker;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentItemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionCodeMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.OjTestCaseResultMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.RateLimitService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentSubmissionService;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * OJ 提交实现：代码提交（幂等）、判题结果视图、代码原文查看。
 *
 * <p>列表一次整行查出（提交 + 判题汇总 + 成员），逐测试点结果批量取回后按提交分组，
 * 替代旧实现逐条回查的 N+1。
 */
@Service
public class AssessmentSubmissionServiceImpl implements AssessmentSubmissionService {

    private static final Set<String> LANGUAGES =
            Set.of("java", "python", "cpp", "javascript", "go", "rust");
    private static final Set<String> STATUSES =
            Set.of("RECEIVED", "JUDGING", "JUDGED", "FAILED", "NEEDS_REVIEW");
    /** 正式提交每人每场考核每分钟最多 10 次，防止无上限刷提交把判题队列打满。 */
    private static final int SUBMISSIONS_PER_MINUTE = 10;

    private final AssessmentSubmissionMapper submissions;
    private final AssessmentSubmissionCodeMapper codes;
    private final AssessmentMapper assessments;
    private final AssessmentProblemMapper problems;
    private final AssessmentItemMapper items;
    private final MemberMapper members;
    private final AssessmentAuditMapper audits;
    private final OjTestCaseResultMapper testCaseResults;
    private final IdempotencyService idem;
    private final Clock clock;
    private final AssessmentJudgeWorker judgeWorker;
    private final RateLimitService rateLimit;
    private final JsonMapper json = JsonMapper.builder().build();

    public AssessmentSubmissionServiceImpl(
            AssessmentSubmissionMapper submissions,
            AssessmentSubmissionCodeMapper codes,
            AssessmentMapper assessments,
            AssessmentProblemMapper problems,
            AssessmentItemMapper items,
            MemberMapper members,
            AssessmentAuditMapper audits,
            OjTestCaseResultMapper testCaseResults,
            IdempotencyService idem,
            Clock clock,
            AssessmentJudgeWorker judgeWorker,
            RateLimitService rateLimit) {
        this.submissions = submissions;
        this.codes = codes;
        this.assessments = assessments;
        this.problems = problems;
        this.items = items;
        this.members = members;
        this.audits = audits;
        this.testCaseResults = testCaseResults;
        this.idem = idem;
        this.clock = clock;
        this.judgeWorker = judgeWorker;
        this.rateLimit = rateLimit;
    }

    @Override
    public IdempotentResponse<Map<String, Object>> create(
            long assessmentId, Map<String, Object> request, SessionPrincipal actor, String key) {
        if (!"STUDENT".equals(actor.role()) || actor.memberId() == null) {
            throw forbidden();
        }
        long problemId = validate(request, assessmentId, actor);
        long[] created = new long[1];
        var result =
                idem.execute(
                        actor,
                        "POST",
                        "/api/v1/assessments/" + assessmentId + "/submissions",
                        key,
                        request,
                        () -> {
                            rateLimit.check(
                                    "assessment-submission:"
                                            + actor.userId()
                                            + ":"
                                            + assessmentId,
                                    SUBMISSIONS_PER_MINUTE,
                                    60);
                            LocalDateTime now = nowUtc();
                            var submission = new AssessmentSubmission();
                            submission.setAssessmentId(assessmentId);
                            submission.setProblemId(problemId);
                            submission.setMemberId(actor.memberId());
                            submission.setLanguage((String) request.get("language"));
                            submission.setCodeLocator("controlled-db-code");
                            submission.setCodeHash(hash((String) request.get("code")));
                            submission.setStatus("RECEIVED");
                            submission.setVersion(1L);
                            submission.setSubmittedAt(now);
                            submission.setUpdatedAt(now);
                            submissions.insert(submission); // MP 回填 AUTO 主键
                            long id = submission.getId();
                            var codeRow = new AssessmentSubmissionCode();
                            codeRow.setSubmissionId(id);
                            codeRow.setCodeText((String) request.get("code"));
                            codeRow.setCreatedAt(now);
                            codes.insert(codeRow);
                            submissions.update(
                                    null,
                                    Wrappers.<AssessmentSubmission>lambdaUpdate()
                                            .set(AssessmentSubmission::getCodeLocator, "controlled-db-code:" + id)
                                            .eq(AssessmentSubmission::getId, id));
                            audit(actor.userId(), "SUBMISSION_CREATED", id, "Submission created");
                            created[0] = id;
                            return IdempotentResponse.of(201, ApiResponse.success(response(id)));
                        });
        if (created[0] > 0) {
            judgeWorker.enqueue(created[0]);
        }
        return result;
    }

    @Override
    public Map<String, Object> get(long id, SessionPrincipal actor) {
        var row = submissionDirection(id);
        requireVisible(actor, row);
        var out = response(id);
        if (out.get("judgeResult") instanceof Map<?, ?> judge) {
            @SuppressWarnings("unchecked")
            var result = (Map<String, Object>) judge;
            var sample = sampleCase(id);
            if (sample != null) {
                result.put("sampleCase", sample);
            }
        }
        return out;
    }

    @Override
    public PageResult<Map<String, Object>> list(
            SessionPrincipal actor,
            int page,
            int size,
            String assessmentValue,
            String problemValue,
            String memberValue,
            String status,
            String language) {
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        if (language != null && !LANGUAGES.contains(language)) {
            throw bad();
        }
        Long assessmentId = assessmentValue == null ? null : parseId(assessmentValue);
        Long problemId = problemValue == null ? null : parseId(problemValue);
        Long memberId = memberValue == null ? null : parseId(memberValue);
        if (status != null && !STATUSES.contains(status)) {
            throw bad();
        }
        String role = actor.role();
        if (!"STUDENT".equals(role) && !"DIRECTION_LEADER".equals(role) && !"COLLEGE_ADMIN".equals(role)) {
            throw forbidden();
        }
        var result =
                submissions.selectSubmissionPage(
                        Page.of(page, size),
                        role,
                        "STUDENT".equals(role) ? actor.memberId() : null,
                        "DIRECTION_LEADER".equals(role) ? actor.managedDirectionIds() : null,
                        assessmentId,
                        problemId,
                        memberId,
                        status,
                        language);
        var ids = new ArrayList<Long>();
        for (var row : result.getRecords()) {
            ids.add(row.id());
        }
        var resultsBySubmission = testCaseResultsByIds(ids);
        var items = new ArrayList<Map<String, Object>>();
        for (var row : result.getRecords()) {
            items.add(responseOf(row, resultsBySubmission.getOrDefault(row.id(), List.of())));
        }
        return PageResult.of(items, page, size, result.getTotal());
    }

    @Override
    public Map<String, Object> code(long id, SessionPrincipal actor) {
        var row = submissionDirection(id);
        requireVisible(actor, row);
        var codeRow = codes.selectById(id);
        if (codeRow == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        boolean owner =
                "STUDENT".equals(actor.role())
                        && actor.memberId() != null
                        && row.memberId() != null
                        && actor.memberId().longValue() == row.memberId();
        if (!owner) {
            audit(actor.userId(), "SUBMISSION_CODE_VIEWED", id, "Submission code viewed");
        }
        var out = new LinkedHashMap<String, Object>();
        out.put("submissionId", String.valueOf(id));
        out.put("language", row.language());
        out.put("code", String.valueOf(codeRow.getCodeText()));
        return out;
    }

    // ---- 校验 ------------------------------------------------------------

    private long validate(Map<String, Object> request, long assessmentId, SessionPrincipal actor) {
        if (request == null || !Set.of("problemId", "language", "code").equals(request.keySet())) {
            throw bad();
        }
        long problemId = parseId(request.get("problemId"));
        String language = request.get("language") instanceof String value ? value : null;
        if (language == null || !LANGUAGES.contains(language)) {
            throw bad();
        }
        if (!(request.get("code") instanceof String code) || code.isBlank() || code.length() > 200000) {
            throw bad();
        }
        var assessment = assessments.selectById(assessmentId);
        if (assessment == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        // 方向不符仍按不存在处理（404），不泄露其他方向的考核。
        if (!"COLLEGE_ADMIN".equals(actor.role())
                && !memberDirection(actor.memberId()).equals(assessment.getDirectionId())) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        Instant now = clock.instant();
        String status = assessment.getStatus();
        // 已关闭 / 已归档，或已发布但过了截止时间：明确告诉学生「考核已关闭」，不要笼统报「资源不存在」。
        // 草稿状态的考核对学员一律当作不存在，不因日期已过就暴露它存在。
        boolean closed =
                Set.of("CLOSED", "ARCHIVED").contains(status)
                        || ("PUBLISHED".equals(status) && now.isAfter(toInstant(assessment.getEndAt())));
        if (closed) {
            throw new ApiException(409, ErrorCode.ASSESSMENT_CLOSED, "status=" + status);
        }
        // 草稿、以及已发布但还没到开始时间：维持原来的 404 口径，本次不动。
        if (!"PUBLISHED".equals(status) || now.isBefore(toInstant(assessment.getStartAt()))) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        if (!languageList(assessment.getAllowedLanguages()).contains(language)) {
            throw bad();
        }
        Long attached =
                items.selectCount(
                        Wrappers.<AssessmentItem>lambdaQuery()
                                .eq(AssessmentItem::getAssessmentId, assessmentId)
                                .eq(AssessmentItem::getProblemId, problemId)
                                .eq(AssessmentItem::getItemType, "PROGRAM"));
        if (attached == null || attached == 0) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        var problem = problems.selectById(problemId);
        if (problem == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        if (!languageList(problem.getAllowedLanguages()).contains(language)) {
            throw bad();
        }
        return problemId;
    }

    private Long memberDirection(Long memberId) {
        if (memberId == null) {
            throw forbidden();
        }
        var member = members.selectById(memberId);
        // 成员在册才能走到这里；无行时与旧实现的查询异常一样按运行时错误上抛。
        return member.getDirectionId();
    }

    // ---- 视图装配 --------------------------------------------------------

    private Map<String, Object> response(long id) {
        var row = submissions.selectSubmissionDetail(id);
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return responseOf(row, testCaseResultsOf(id));
    }

    private Map<String, Object> responseOf(
            AssessmentSubmissionMapper.SubmissionListRow row,
            List<AssessmentSubmissionMapper.TestCaseResultRow> caseResults) {
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(row.id()));
        out.put("assessmentId", String.valueOf(row.assessmentId()));
        out.put("problemId", String.valueOf(row.problemId()));
        out.put("memberId", String.valueOf(row.memberId()));
        out.put("memberName", row.memberName());
        out.put("memberStudentNo", row.memberStudentNo());
        out.put("language", row.language());
        out.put("status", row.status());
        out.put("codeHash", hex(row.codeHash()));
        out.put("version", row.version());
        out.put("submittedAt", time(row.submittedAt()));
        out.put("judgedAt", row.judgedAt() == null ? null : time(row.judgedAt()));
        if (row.verdict() != null) {
            var judge = new LinkedHashMap<String, Object>();
            judge.put("verdict", row.verdict());
            judge.put("passedTestCases", row.passedTestCases());
            judge.put("totalTestCases", row.totalTestCases());
            judge.put("timeMs", row.timeMs());
            judge.put("memoryKb", row.memoryKb());
            judge.put("safeError", row.safeError());
            judge.put("testCaseResults", caseResultMaps(caseResults));
            out.put("judgeResult", judge);
        }
        return out;
    }

    private List<Map<String, Object>> caseResultMaps(
            List<AssessmentSubmissionMapper.TestCaseResultRow> rows) {
        var results = new ArrayList<Map<String, Object>>();
        for (var row : rows) {
            var result = new LinkedHashMap<String, Object>();
            result.put("position", row.position());
            result.put("verdict", row.verdict());
            result.put("timeMs", row.timeMs());
            result.put("memoryKb", row.memoryKb());
            result.put("safeError", row.safeError());
            results.add(result);
        }
        return results;
    }

    private List<AssessmentSubmissionMapper.TestCaseResultRow> testCaseResultsOf(long submissionId) {
        var rows = new ArrayList<AssessmentSubmissionMapper.TestCaseResultRow>();
        for (var row :
                testCaseResults.selectList(
                        Wrappers.<OjTestCaseResult>lambdaQuery()
                                .eq(OjTestCaseResult::getSubmissionId, submissionId)
                                .orderByAsc(OjTestCaseResult::getPosition))) {
            rows.add(
                    new AssessmentSubmissionMapper.TestCaseResultRow(
                            row.getSubmissionId(),
                            row.getPosition(),
                            row.getVerdict(),
                            row.getTimeMs(),
                            row.getMemoryKb(),
                            row.getSafeError()));
        }
        return rows;
    }

    private Map<Long, List<AssessmentSubmissionMapper.TestCaseResultRow>> testCaseResultsByIds(
            List<Long> submissionIds) {
        var out = new LinkedHashMap<Long, List<AssessmentSubmissionMapper.TestCaseResultRow>>();
        if (submissionIds.isEmpty()) {
            return out;
        }
        for (var row : submissions.selectTestCaseResults(submissionIds)) {
            out.computeIfAbsent(row.submissionId(), ignored -> new ArrayList<>()).add(row);
        }
        return out;
    }

    /**
     * 给学生一个参考测试点：优先从失败用例里按提交号稳定挑选一个，
     * 全部通过时退回随机一个；只返回截断后的输入、实际输出和期望输出。
     */
    private Map<String, Object> sampleCase(long submissionId) {
        var rows =
                testCaseResults.selectList(
                        Wrappers.<OjTestCaseResult>lambdaQuery()
                                .eq(OjTestCaseResult::getSubmissionId, submissionId)
                                .orderByAsc(OjTestCaseResult::getPosition));
        if (rows.isEmpty()) {
            return null;
        }
        var failed = new ArrayList<OjTestCaseResult>();
        for (var row : rows) {
            if (!"ACCEPTED".equals(row.getVerdict())) {
                failed.add(row);
            }
        }
        var pool = failed.isEmpty() ? rows : failed;
        int index = (int) Math.floorMod(submissionId * 31L + 7, pool.size());
        var row = pool.get(index);
        var out = new LinkedHashMap<String, Object>();
        out.put("position", row.getPosition());
        out.put("verdict", row.getVerdict());
        out.put("input", row.getInputPreview());
        out.put("actualOutput", row.getActualOutput());
        out.put("expectedOutput", row.getExpectedOutput());
        return out;
    }

    // ---- 访问控制 --------------------------------------------------------

    private AssessmentSubmissionMapper.SubmissionDirectionRow submissionDirection(long id) {
        var row = submissions.selectSubmissionDirection(id);
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private void requireVisible(SessionPrincipal actor, AssessmentSubmissionMapper.SubmissionDirectionRow row) {
        long memberId = row.memberId() == null ? 0 : row.memberId();
        long directionId = row.directionId();
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return;
        }
        if ("STUDENT".equals(actor.role()) && actor.memberId() != null && actor.memberId() == memberId) {
            return;
        }
        if ("DIRECTION_LEADER".equals(actor.role()) && actor.managedDirectionIds().contains(directionId)) {
            return;
        }
        throw new ApiException(404, ErrorCode.NOT_FOUND);
    }

    // ---- 审计与通用 ------------------------------------------------------

    private void audit(long actorUserId, String action, long resourceId, String summary) {
        var row = new AssessmentAudit();
        row.setActorUserId(actorUserId);
        row.setAction(action);
        row.setResourceType("SUBMISSION");
        row.setResourceId(resourceId);
        row.setSummary(summary);
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        audits.insert(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    @SuppressWarnings("unchecked")
    private static List<String> languageList(String value) {
        if (value == null) {
            return List.of();
        }
        try {
            return JsonMapper.builder().build().readValue(value, List.class);
        } catch (RuntimeException error) {
            return List.of();
        }
    }

    private static long parseId(Object value) {
        if (!(value instanceof String text) || !text.matches("[1-9][0-9]{0,18}")) {
            throw bad();
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException error) {
            throw bad();
        }
    }

    private static byte[] hash(String code) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static String hex(byte[] value) {
        return value == null ? null : HexFormat.of().formatHex(value);
    }

    private static Instant toInstant(LocalDateTime value) {
        return value.toInstant(ZoneOffset.UTC);
    }

    private String time(LocalDateTime value) {
        return value.toInstant(ZoneOffset.UTC)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .toOffsetDateTime()
                .toString();
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }

    private static ApiException forbidden() {
        return new ApiException(403, ErrorCode.FORBIDDEN);
    }
}
