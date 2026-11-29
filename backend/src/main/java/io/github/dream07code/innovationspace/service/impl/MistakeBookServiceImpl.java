package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.dream07code.innovationspace.ai.scoring.SubmissionReportAi;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.config.properties.ScoringProperties;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import io.github.dream07code.innovationspace.entity.AssessmentSubmissionCode;
import io.github.dream07code.innovationspace.entity.OjTestCaseResult;
import io.github.dream07code.innovationspace.entity.ProblemPracticeAttempt;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionCodeMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionMapper;
import io.github.dream07code.innovationspace.mapper.OjTestCaseResultMapper;
import io.github.dream07code.innovationspace.mapper.ProblemPracticeAttemptMapper;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.MistakeBookService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 错题本实现。
 *
 * <p>两类记录合并成「每题最近一次尝试」：正式提交（有判题结果、有代码、有 AI 批改报告）
 * 与题库练习（只有判题结论 + V20 起保存的代码）。最近一次已经通过就不再算错题。
 *
 * <p>AI 错因按需生成，不落库：与批改报告一样按提交/练习 id 缓存在进程内，
 * 模型改动后最多等一个 TTL；模型不可用时如实返回 available=false，不编造原因。
 */
@Service
public class MistakeBookServiceImpl implements MistakeBookService {
    private static final Logger log = LoggerFactory.getLogger(MistakeBookServiceImpl.class);
    private static final int MAX_CACHE_ENTRIES = 200;
    private static final long CACHE_TTL_MS = 30 * 60 * 1000L;
    private static final long AI_WAIT_SECONDS = 20;
    private static final int MAX_FAILED_CASES = 3;

    private final AssessmentSubmissionMapper submissions;
    private final AssessmentSubmissionCodeMapper codes;
    private final AssessmentProblemMapper problems;
    private final OjTestCaseResultMapper judgeCaseResults;
    private final ProblemPracticeAttemptMapper practices;
    private final SubmissionReportAi ai;
    private final ScoringProperties aiProperties;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Clock clock;

    private final Map<String, Cached> cache =
            Collections.synchronizedMap(
                    new LinkedHashMap<>(16, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
                            return size() > MAX_CACHE_ENTRIES;
                        }
                    });
    private final Semaphore aiSlots;

    public MistakeBookServiceImpl(
            AssessmentSubmissionMapper submissions,
            AssessmentSubmissionCodeMapper codes,
            AssessmentProblemMapper problems,
            OjTestCaseResultMapper judgeCaseResults,
            ProblemPracticeAttemptMapper practices,
            SubmissionReportAi ai,
            ScoringProperties aiProperties,
            Clock clock) {
        this.submissions = submissions;
        this.codes = codes;
        this.problems = problems;
        this.judgeCaseResults = judgeCaseResults;
        this.practices = practices;
        this.ai = ai;
        this.aiProperties = aiProperties;
        this.clock = clock;
        this.aiSlots = new Semaphore(Math.max(2, aiProperties.getMaxConcurrency()));
    }

    private record Attempt(
            long problemId,
            String source,
            long refId,
            Long assessmentId,
            String language,
            Instant at,
            String verdict,
            int passed,
            int total,
            String safeError) {}

    private record Cached(SubmissionReportAi.Analysis analysis, long createdAt) {}

    @Override
    public Map<String, Object> list(SessionPrincipal actor) {
        long memberId = requireStudent(actor);
        var rows =
                latestAttempts(memberId).values().stream()
                        .filter(attempt -> !"ACCEPTED".equals(attempt.verdict()))
                        .toList();

        var problemRows = problemSummaries(rows.stream().map(Attempt::problemId).toList());
        var items = new ArrayList<Map<String, Object>>();
        for (var attempt : rows) {
            var problem = problemRows.get(attempt.problemId());
            var out = new LinkedHashMap<String, Object>();
            out.put("problemId", String.valueOf(attempt.problemId()));
            out.put("title", problem == null ? "题目 #" + attempt.problemId() : problem.get("title"));
            out.put("difficulty", problem == null ? "MEDIUM" : problem.get("difficulty"));
            out.put("tags", problem == null ? List.of() : tags(problem.get("tags")));
            out.put("source", attempt.source());
            out.put(
                    "submissionId",
                    "SUBMISSION".equals(attempt.source()) ? String.valueOf(attempt.refId()) : null);
            out.put(
                    "assessmentId",
                    attempt.assessmentId() == null ? null : String.valueOf(attempt.assessmentId()));
            out.put(
                    "attemptId",
                    "PRACTICE".equals(attempt.source()) ? String.valueOf(attempt.refId()) : null);
            out.put("language", attempt.language());
            out.put("verdict", attempt.verdict());
            out.put("passedTestCases", attempt.passed());
            out.put("totalTestCases", attempt.total());
            out.put("safeError", attempt.safeError());
            out.put("lastSubmittedAt", time(attempt.at()));
            items.add(out);
        }
        items.sort(
                (left, right) ->
                        String.valueOf(right.get("lastSubmittedAt"))
                                .compareTo(String.valueOf(left.get("lastSubmittedAt"))));
        var response = new LinkedHashMap<String, Object>();
        response.put("items", items);
        response.put("total", items.size());
        return response;
    }

    @Override
    public Map<String, Object> cause(long problemId, SessionPrincipal actor) {
        long memberId = requireStudent(actor);
        var attempt = latestWrongAttempt(memberId, problemId);
        var out = new LinkedHashMap<String, Object>();
        if (attempt == null) {
            out.put("available", false);
            out.put("error", "这道题最近一次尝试已经通过，或者还没有做错记录。");
            return out;
        }

        String cacheKey = attempt.source() + ":" + attempt.refId();
        var hit = cache.get(cacheKey);
        if (hit != null && clock.millis() - hit.createdAt() < CACHE_TTL_MS) {
            out.put("available", true);
            out.put("cause", hit.analysis().cause());
            out.put("model", hit.analysis().model());
            out.put("cached", true);
            return out;
        }

        if (!aiProperties.isEnabled() || !"openai-compatible".equals(aiProperties.getProvider())) {
            out.put("available", false);
            out.put("error", "AI 批改未启用，暂时无法生成错因。");
            return out;
        }

        String code = code(attempt);
        if (code == null || code.isBlank()) {
            out.put("available", false);
            out.put("error", "这次尝试没有保存代码（历史记录），无法生成 AI 错因。");
            return out;
        }

        var problem = problems.selectById(problemId);
        if (problem == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }

        var input =
                new SubmissionReportAi.ReportInput(
                        problem.getTitle(),
                        problem.getDifficulty(),
                        problem.getDescription(),
                        attempt.language(),
                        code,
                        attempt.verdict(),
                        attempt.passed(),
                        attempt.total(),
                        attempt.safeError(),
                        "SUBMISSION".equals(attempt.source()) ? failedCases(attempt.refId()) : List.of());

        boolean acquired;
        try {
            acquired = aiSlots.tryAcquire(AI_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            acquired = false;
        }
        if (!acquired) {
            out.put("available", false);
            out.put("error", "AI 批改繁忙，请稍后重试。");
            return out;
        }
        try {
            var analysis = ai.analyze(input);
            cache.put(cacheKey, new Cached(analysis, clock.millis()));
            out.put("available", true);
            out.put("cause", analysis.cause());
            out.put("model", analysis.model());
            out.put("cached", false);
            return out;
        } catch (SubmissionReportAi.Unavailable error) {
            log.warn("Mistake cause unavailable for {}: {}", cacheKey, error.getMessage());
            out.put("available", false);
            out.put("error", "AI 批改暂不可用，请稍后重试。");
            return out;
        } finally {
            aiSlots.release();
        }
    }

    @Override
    public Map<String, Object> lastCode(long problemId, SessionPrincipal actor) {
        long memberId = requireStudent(actor);
        var attempt = latestWrongAttempt(memberId, problemId);
        var out = new LinkedHashMap<String, Object>();
        if (attempt == null) {
            out.put("available", false);
            return out;
        }
        String code = code(attempt);
        out.put("available", code != null && !code.isBlank());
        out.put("source", attempt.source());
        out.put("language", attempt.language());
        out.put("code", code == null ? "" : code);
        return out;
    }

    // -------------------------------------------------------------------------
    // 查询
    // -------------------------------------------------------------------------

    /** 每题最近一次尝试；正式提交与练习一起比时间，谁新用谁。 */
    private Map<Long, Attempt> latestAttempts(long memberId) {
        var latest = new LinkedHashMap<Long, Attempt>();

        for (var row : submissions.selectJudgedSubmissionsByMember(memberId)) {
            keepLatest(
                    latest,
                    new Attempt(
                            row.problemId(),
                            "SUBMISSION",
                            row.submissionId(),
                            row.assessmentId(),
                            row.language(),
                            toInstant(row.submittedAt()),
                            row.verdict(),
                            row.passedTestCases(),
                            row.totalTestCases(),
                            row.safeError()));
        }

        for (var row :
                practices.selectList(
                        Wrappers.<ProblemPracticeAttempt>lambdaQuery()
                                .eq(ProblemPracticeAttempt::getMemberId, memberId))) {
            keepLatest(
                    latest,
                    new Attempt(
                            row.getProblemId(),
                            "PRACTICE",
                            row.getId(),
                            null,
                            row.getLanguage(),
                            toInstant(row.getCreatedAt()),
                            row.getVerdict(),
                            row.getPassedTestCases(),
                            row.getTotalTestCases(),
                            null));
        }

        return latest;
    }

    private static void keepLatest(Map<Long, Attempt> latest, Attempt candidate) {
        var current = latest.get(candidate.problemId());
        if (current == null || !candidate.at().isBefore(current.at())) {
            latest.put(candidate.problemId(), candidate);
        }
    }

    private Attempt latestWrongAttempt(long memberId, long problemId) {
        var attempt = latestAttempts(memberId).get(problemId);
        if (attempt == null || "ACCEPTED".equals(attempt.verdict())) {
            return null;
        }
        return attempt;
    }

    private Map<Long, Map<String, Object>> problemSummaries(List<Long> ids) {
        var out = new LinkedHashMap<Long, Map<String, Object>>();
        if (ids.isEmpty()) {
            return out;
        }
        for (var problem : problems.selectByIds(ids)) {
            var row = new LinkedHashMap<String, Object>();
            row.put("title", problem.getTitle());
            row.put("difficulty", problem.getDifficulty());
            row.put("tags", problem.getTags());
            out.put(problem.getId(), row);
        }
        return out;
    }

    private String code(Attempt attempt) {
        if ("SUBMISSION".equals(attempt.source())) {
            AssessmentSubmissionCode row = codes.selectById(attempt.refId());
            return row == null ? null : row.getCodeText();
        }
        ProblemPracticeAttempt row = practices.selectById(attempt.refId());
        return row == null ? null : row.getCode();
    }

    private List<SubmissionReportAi.FailedCase> failedCases(long submissionId) {
        var out = new ArrayList<SubmissionReportAi.FailedCase>();
        for (var row :
                judgeCaseResults.selectList(
                        Wrappers.<OjTestCaseResult>lambdaQuery()
                                .eq(OjTestCaseResult::getSubmissionId, submissionId)
                                .ne(OjTestCaseResult::getVerdict, "ACCEPTED")
                                .orderByAsc(OjTestCaseResult::getPosition)
                                .last("LIMIT " + MAX_FAILED_CASES))) {
            out.add(
                    new SubmissionReportAi.FailedCase(
                            row.getPosition(),
                            row.getVerdict(),
                            row.getInputPreview(),
                            row.getActualOutput(),
                            row.getExpectedOutput()));
        }
        return out;
    }

    // -------------------------------------------------------------------------
    // 辅助
    // -------------------------------------------------------------------------

    private static long requireStudent(SessionPrincipal actor) {
        if (!"STUDENT".equals(actor.role()) || actor.memberId() == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
        return actor.memberId();
    }

    private List<String> tags(Object raw) {
        if (raw == null) {
            return List.of();
        }
        try {
            return json.readValue(
                    String.valueOf(raw),
                    json.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (Exception error) {
            return List.of();
        }
    }

    /** 库里时间列按 UTC 存，实体取出来是 LocalDateTime，统一转 Instant。 */
    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    private static String time(Instant value) {
        return value.atZone(ZoneId.of("Asia/Shanghai")).toOffsetDateTime().toString();
    }
}
