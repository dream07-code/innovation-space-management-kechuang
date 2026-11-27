package io.github.dream07code.innovationspace.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.dream07code.innovationspace.ai.problemgen.AiProblemCancellationRegistry;
import io.github.dream07code.innovationspace.ai.problemgen.ProblemDraft;
import io.github.dream07code.innovationspace.ai.problemgen.ProblemGenerator;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.dto.AiGenerateRequest;
import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.judge.OjVerdict;
import io.github.dream07code.innovationspace.judge.adapter.OjAdapter;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.ProblemAssessmentTestCaseMapper;
import io.github.dream07code.innovationspace.mapper.ProblemPracticeTestCaseMapper;
import io.github.dream07code.innovationspace.security.RateLimitService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.vo.AssessmentProblemDetailVO;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/**
 * AI 出题的校验与落库边界。
 *
 * <p>这里钉两件事：参考解法跑不过时绝不落库；第一次失败会带着失败原因重生成一次。
 * 判题器与数据库都用替身，真实编译执行放在端到端验证里跑。
 */
class AiProblemGenerationServiceImplTest {
    private static final SessionPrincipal STUDENT =
            new SessionPrincipal(301L, 41L, "STUDENT", List.of(), false, 1L, 9001L);
    private static final long PROBLEM_ID = 2001L;

    private ProblemGenerator generator;
    private OjAdapter adapter;
    private AssessmentProblemService problems;
    private AssessmentProblemMapper problemMapper;
    private ProblemAssessmentTestCaseMapper assessmentCaseMapper;
    private ProblemPracticeTestCaseMapper practiceCaseMapper;
    private AssessmentAuditMapper auditMapper;
    private RateLimitService rateLimit;
    private AiProblemGenerationServiceImpl service;

    @BeforeEach
    void setUp() {
        generator = mock(ProblemGenerator.class);
        adapter = mock(OjAdapter.class);
        problems = mock(AssessmentProblemService.class);
        problemMapper = mock(AssessmentProblemMapper.class);
        assessmentCaseMapper = mock(ProblemAssessmentTestCaseMapper.class);
        practiceCaseMapper = mock(ProblemPracticeTestCaseMapper.class);
        auditMapper = mock(AssessmentAuditMapper.class);
        rateLimit = mock(RateLimitService.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(problemMapper.insert(any(io.github.dream07code.innovationspace.entity.AssessmentProblem.class))).thenAnswer(inv -> {
            inv.getArgument(0, io.github.dream07code.innovationspace.entity.AssessmentProblem.class).setId(PROBLEM_ID);
            return 1;
        });

        service = new AiProblemGenerationServiceImpl(
                problemMapper, assessmentCaseMapper, practiceCaseMapper, auditMapper,
                generator, adapter, problems, rateLimit,
                new AiProblemCancellationRegistry(),
                Clock.fixed(Instant.parse("2026-11-16T00:00:00Z"), ZoneOffset.UTC), manager);
    }

    @Test
    void savesProblemWhenReferenceSolutionPassesAllCases() {
        when(generator.generate(any())).thenReturn(draft());
        when(adapter.judge(any())).thenReturn(accepted());
        when(problems.detail(anyLong(), any())).thenReturn(detail());

        var result = service.generate(request(), STUDENT);

        assertEquals(String.valueOf(PROBLEM_ID), result.problem().id());
        assertTrue(result.referenceCode().contains("class Solution"));
        assertEquals(4, result.testCases().size());
        verify(generator).generate(any());
        verify(adapter, times(4)).judge(any());
        verify(problems).detail(PROBLEM_ID, STUDENT);
    }

    @Test
    void retriesOnceWithFeedbackThenSaves() {
        when(generator.generate(any())).thenReturn(draft());
        when(adapter.judge(any()))
                .thenReturn(wrongAnswer())
                .thenReturn(accepted(), accepted(), accepted(), accepted());
        when(problems.detail(anyLong(), any())).thenReturn(detail());

        var result = service.generate(request(), STUDENT);

        assertNotNull(result.problem());
        var requests = ArgumentCaptor.forClass(ProblemGenerator.Request.class);
        verify(generator, times(2)).generate(requests.capture());
        List<ProblemGenerator.Request> captured = new ArrayList<>(requests.getAllValues());
        assertEquals(null, captured.get(0).feedback());
        assertTrue(captured.get(1).feedback().contains("第 1 个测试点"), captured.get(1).feedback());
    }

    @Test
    void failsWithoutWritingWhenBothAttemptsFail() {
        when(generator.generate(any())).thenReturn(draft());
        when(adapter.judge(any())).thenReturn(wrongAnswer());

        var error = assertThrows(ApiException.class, () -> service.generate(request(), STUDENT));

        assertEquals(503, error.status());
        verify(generator, times(2)).generate(any());
        verify(problemMapper, never()).insert(any(io.github.dream07code.innovationspace.entity.AssessmentProblem.class));
        verify(problems, never()).detail(anyLong(), any());
    }

    @Test
    void rejectsNonStudent() {
        var teacher = new SessionPrincipal(302L, 42L, "DIRECTION_LEADER", List.of(1L), false, 1L, 9002L);

        var error = assertThrows(ApiException.class, () -> service.generate(request(), teacher));

        assertEquals(403, error.status());
        verify(generator, never()).generate(any());
    }

    private static AiGenerateRequest request() {
        return new AiGenerateRequest("动态规划", "MEDIUM", "数组", null);
    }

    private static AssessmentProblemDetailVO detail() {
        return new AssessmentProblemDetailVO(
                String.valueOf(PROBLEM_ID), "最大子数组和", "求连续子数组的最大和", "题面",
                "输入", "输出", List.of(), "MEDIUM", List.of("动态规划"), 2000, 262144,
                List.of("java"), "FUNCTION", "maxSubArray", List.of("int[]"), "int",
                "PUBLISHED", "AI", "41", 1L,
                java.time.OffsetDateTime.now(), java.time.OffsetDateTime.now());
    }

    private static OjJudgeResult accepted() {
        return new OjJudgeResult(OjVerdict.ACCEPTED, 1, 1, 12, 2048, null);
    }

    private static OjJudgeResult wrongAnswer() {
        return new OjJudgeResult(
                OjVerdict.WRONG_ANSWER, 0, 1, 12, 2048, null,
                List.of(new OjJudgeResult.TestCaseResult(1, OjVerdict.WRONG_ANSWER, 12, 2048, null, "0")));
    }

    private static ProblemDraft draft() {
        return new ProblemDraft(
                "最大子数组和", "求连续子数组的最大和",
                "给定整数数组 nums，返回和最大的连续子数组的和。",
                "参数 nums：整数数组。", "返回一个整数。",
                List.of(
                        Map.of("input", "[[-2,1,-3,4,-1,2,1,-5,4]]", "output", "6"),
                        Map.of("input", "[[1]]", "output", "1")),
                List.of("动态规划", "数组"), "maxSubArray", List.of("int[]"), "int",
                2000, 262144,
                "class Solution { public int maxSubArray(int[] nums) { return 0; } }",
                List.of(
                        new ProblemDraft.TestCase("[[-2,1,-3,4,-1,2,1,-5,4]]", "6", false),
                        new ProblemDraft.TestCase("[[1]]", "1", false),
                        new ProblemDraft.TestCase("[[5,4,-1,7,8]]", "23", false),
                        new ProblemDraft.TestCase("[[-1]]", "-1", true)));
    }
}
