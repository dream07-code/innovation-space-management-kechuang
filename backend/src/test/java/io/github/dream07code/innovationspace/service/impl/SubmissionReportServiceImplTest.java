package io.github.dream07code.innovationspace.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.dream07code.innovationspace.ai.scoring.SubmissionReportAi;
import io.github.dream07code.innovationspace.config.properties.ScoringProperties;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.entity.AssessmentSubmissionCode;
import io.github.dream07code.innovationspace.entity.OjTestCaseResult;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionCodeMapper;
import io.github.dream07code.innovationspace.mapper.OjTestCaseResultMapper;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.service.AssessmentSubmissionService;
import io.github.dream07code.innovationspace.service.QuizReviewService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 批改报告的缓存语义。
 *
 * <p>只缓存成功的 AI 结论：AI 没配好时返回的「不可用」一旦被缓存，用户配好密钥后
 * 还要等整个 TTL 才能看到真实批改，这是必须钉死的行为。
 */
class SubmissionReportServiceImplTest {
    private static final long SUBMISSION_ID = 7001L;
    private static final long PROBLEM_ID = 6001L;
    private static final long ASSESSMENT_ID = 5001L;
    private static final SessionPrincipal ACTOR =
            new SessionPrincipal(1L, 101L, "STUDENT", List.of(), false, 1L, 1L);

    private SubmissionReportAi ai;
    private SubmissionReportServiceImpl service;

    @BeforeEach
    void setUp() {
        var submissions = mock(AssessmentSubmissionService.class);
        var problems = mock(AssessmentProblemService.class);
        var quizReviews = mock(QuizReviewService.class);
        ai = mock(SubmissionReportAi.class);

        when(submissions.get(anyLong(), any())).thenReturn(submission());
        when(problems.get(anyLong(), any())).thenReturn(problem());
        when(quizReviews.summary(anyLong(), any())).thenReturn(Map.of("questions", List.of()));

        var assessments = mock(AssessmentMapper.class);
        when(assessments.selectById(ASSESSMENT_ID)).thenReturn(assessment());
        var problemRows = mock(AssessmentProblemMapper.class);
        when(problemRows.selectNextProblemInAssessment(ASSESSMENT_ID, "EASY", PROBLEM_ID))
                .thenReturn(new AssessmentProblemMapper.NextProblemRow(6002L, "三数最大值", "EASY"));
        when(problemRows.selectNextProblemByDifficulty("EASY", PROBLEM_ID))
                .thenReturn(new AssessmentProblemMapper.NextProblemRow(6003L, "全库同难度题", "EASY"));
        var codes = mock(AssessmentSubmissionCodeMapper.class);
        when(codes.selectById(SUBMISSION_ID)).thenReturn(code());
        var testCaseResults = mock(OjTestCaseResultMapper.class);
        when(testCaseResults.selectList(any())).thenReturn(List.of(failedCase()));

        var properties = new ScoringProperties();
        properties.setEnabled(true);
        properties.setProvider("openai-compatible");
        properties.setBaseUrl("https://example.invalid");
        properties.setApiKey("k");
        properties.setModel("mimo-v2.6-flash");

        service =
                new SubmissionReportServiceImpl(
                        submissions,
                        problems,
                        quizReviews,
                        assessments,
                        problemRows,
                        codes,
                        testCaseResults,
                        ai,
                        properties,
                        Clock.fixed(Instant.parse("2026-11-09T00:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void doesNotCacheFailureSoRetryHappensAfterKeyIsFixed() {
        when(ai.analyze(any()))
                .thenThrow(new SubmissionReportAi.Unavailable("AI report provider is not configured"))
                .thenReturn(new SubmissionReportAi.Analysis("第 2 行应为 a+b", List.of("改成加法"), "mimo"));

        var first = service.report(SUBMISSION_ID, ACTOR);
        var second = service.report(SUBMISSION_ID, ACTOR);

        assertEquals(false, ai(first).get("available"));
        assertNotNull(ai(first).get("error"));
        // 第二次必须真的再调一次模型，而不是拿上一次的失败结果顶着
        verify(ai, times(2)).analyze(any());
        assertEquals(true, ai(second).get("available"));
        assertEquals("第 2 行应为 a+b", ai(second).get("cause"));
        assertEquals(false, ai(second).get("cached"));
    }

    @Test
    void cachesSuccessfulResultToAvoidPayingTwice() {
        when(ai.analyze(any()))
                .thenReturn(new SubmissionReportAi.Analysis("边界少一位", List.of("把 < 改成 <="), "mimo"));

        var first = service.report(SUBMISSION_ID, ACTOR);
        var second = service.report(SUBMISSION_ID, ACTOR);

        verify(ai, times(1)).analyze(any());
        assertEquals(false, ai(first).get("cached"));
        assertEquals(true, ai(second).get("cached"));
        assertEquals("边界少一位", ai(second).get("cause"));
    }

    @Test
    void reportsRecommendationEvenWhenAiIsDown() {
        when(ai.analyze(any())).thenThrow(new SubmissionReportAi.Unavailable("boom"));

        var body = service.report(SUBMISSION_ID, ACTOR);

        @SuppressWarnings("unchecked")
        var recommendation = (Map<String, Object>) body.get("recommendation");
        assertEquals("SAME_DIFFICULTY", recommendation.get("rule"));
        assertNotNull(recommendation.get("problem"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> ai(Map<String, Object> body) {
        return (Map<String, Object>) body.get("ai");
    }

    private static Assessment assessment() {
        var row = new Assessment();
        row.setId(ASSESSMENT_ID);
        row.setTitle("第一次阶段考核");
        return row;
    }

    private static AssessmentSubmissionCode code() {
        var row = new AssessmentSubmissionCode();
        row.setSubmissionId(SUBMISSION_ID);
        row.setCodeText("a,b=map(int,input().split())\nprint(a-b)");
        return row;
    }

    private static OjTestCaseResult failedCase() {
        var row = new OjTestCaseResult();
        row.setSubmissionId(SUBMISSION_ID);
        row.setPosition(4);
        row.setVerdict("WRONG_ANSWER");
        row.setInputPreview("2 3");
        row.setActualOutput("-1");
        row.setExpectedOutput("5");
        return row;
    }

    private static Map<String, Object> submission() {
        var judge = new LinkedHashMap<String, Object>();
        judge.put("verdict", "WRONG_ANSWER");
        judge.put("passedTestCases", 3);
        judge.put("totalTestCases", 5);
        judge.put("timeMs", 120);
        judge.put("memoryKb", 32768);
        judge.put("safeError", null);
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(SUBMISSION_ID));
        out.put("assessmentId", String.valueOf(ASSESSMENT_ID));
        out.put("problemId", String.valueOf(PROBLEM_ID));
        out.put("language", "python");
        out.put("status", "JUDGED");
        out.put("memberName", "测试学生");
        out.put("submittedAt", "2026-11-08T20:10:00+08:00");
        out.put("judgedAt", "2026-11-08T20:10:02+08:00");
        out.put("judgeResult", judge);
        return out;
    }

    private static Map<String, Object> problem() {
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(PROBLEM_ID));
        out.put("title", "两数之和");
        out.put("difficulty", "EASY");
        out.put("summary", "求和");
        out.put("description", "读入两个整数，输出它们的和。");
        out.put("tags", List.of("基础"));
        out.put("timeLimitMs", 2000);
        return out;
    }
}
