package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.ai.problemgen.AiProblemCancellationRegistry;
import io.github.dream07code.innovationspace.ai.problemgen.ProblemDraft;
import io.github.dream07code.innovationspace.ai.problemgen.ProblemDraftParser;
import io.github.dream07code.innovationspace.ai.problemgen.ProblemGenerator;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.dto.AiCancelRequest;
import io.github.dream07code.innovationspace.dto.AiGenerateRequest;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import io.github.dream07code.innovationspace.entity.ProblemAssessmentTestCase;
import io.github.dream07code.innovationspace.entity.ProblemPracticeTestCase;
import io.github.dream07code.innovationspace.judge.FunctionHarness;
import io.github.dream07code.innovationspace.judge.adapter.OjAdapter;
import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.judge.OjSubmission;
import io.github.dream07code.innovationspace.judge.OjVerdict;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.ProblemAssessmentTestCaseMapper;
import io.github.dream07code.innovationspace.mapper.ProblemPracticeTestCaseMapper;
import io.github.dream07code.innovationspace.security.RateLimitService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AiProblemGenerationService;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.vo.AiCancelVO;
import io.github.dream07code.innovationspace.vo.AiGeneratedProblemVO;
import io.github.dream07code.innovationspace.vo.AiGeneratedTestCaseVO;
import io.github.dream07code.innovationspace.vo.AssessmentProblemDetailVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 出题实现。
 *
 * <p>流程：模型生成 → 结构校验 → 用 Java 参考解法把每个测试点真跑一遍 → 落库。
 * 自测不过就带着失败原因重生成一次；第二次仍不过直接报错，宁可让学生换个知识点，
 * 也不把「参考解都做不对」的题写进题库。
 *
 * <p>落库状态直接是 PUBLISHED：这是学生自己的练习题，不需要走考核发布流程；
 * {@code source='AI'} 与 {@code owner_member_id} 用于前端打标签和「我的题库」过滤。
 */
@Service
public class AiProblemGenerationServiceImpl implements AiProblemGenerationService {

    private static final Logger log = LoggerFactory.getLogger(AiProblemGenerationServiceImpl.class);

    /** 出题要调模型再跑判题，单次十几秒起步，配额按「10 分钟 6 道」限制。 */
    private static final int GENERATE_REQUESTS = 6;
    private static final int GENERATE_WINDOW_SECONDS = 600;
    private static final int MAX_ATTEMPTS = 2;
    private static final List<String> ALLOWED_LANGUAGES =
            List.of("java", "python", "cpp", "javascript", "go", "rust");

    private final AssessmentProblemMapper problems;
    private final ProblemAssessmentTestCaseMapper assessmentCases;
    private final ProblemPracticeTestCaseMapper practiceCases;
    private final AssessmentAuditMapper assessmentAudit;
    private final ProblemGenerator generator;
    private final OjAdapter adapter;
    private final AssessmentProblemService problemService;
    private final RateLimitService rateLimit;
    private final AiProblemCancellationRegistry cancellations;
    private final Clock clock;
    private final TransactionTemplate tx;

    public AiProblemGenerationServiceImpl(
            AssessmentProblemMapper problems,
            ProblemAssessmentTestCaseMapper assessmentCases,
            ProblemPracticeTestCaseMapper practiceCases,
            AssessmentAuditMapper assessmentAudit,
            ProblemGenerator generator,
            OjAdapter adapter,
            AssessmentProblemService problemService,
            RateLimitService rateLimit,
            AiProblemCancellationRegistry cancellations,
            Clock clock,
            PlatformTransactionManager manager) {
        this.problems = problems;
        this.assessmentCases = assessmentCases;
        this.practiceCases = practiceCases;
        this.assessmentAudit = assessmentAudit;
        this.generator = generator;
        this.adapter = adapter;
        this.problemService = problemService;
        this.rateLimit = rateLimit;
        this.cancellations = cancellations;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    @Override
    public AiGeneratedProblemVO generate(AiGenerateRequest request, SessionPrincipal actor) {
        requireStudent(actor);
        rateLimit.check("ai-problem:" + actor.memberId(), GENERATE_REQUESTS, GENERATE_WINDOW_SECONDS);

        long startedAt = clock.millis();
        ProblemDraft draft = null;
        String feedback = null;
        try {
            for (int attempt = 1; attempt <= MAX_ATTEMPTS && draft == null; attempt++) {
                // 取消后就别再重试了：学生已经不要这道题，省一次模型调用和自测。
                if (isCancelled(request, actor)) {
                    throw cancelled();
                }
                try {
                    var candidate = generator.generate(
                            new ProblemGenerator.Request(request.topic(), request.difficulty(), request.category(), feedback));
                    var failure = verify(candidate);
                    if (failure.isEmpty()) {
                        draft = candidate;
                    } else {
                        feedback = failure.get();
                        log.info("AI problem failed self-check (attempt {}/{}): {}", attempt, MAX_ATTEMPTS, feedback);
                    }
                } catch (ProblemDraftParser.InvalidDraft error) {
                    feedback = "输出不符合题目规格：" + error.getMessage();
                    log.info("AI problem draft invalid (attempt {}/{}): {}", attempt, MAX_ATTEMPTS, error.getMessage());
                } catch (ProblemGenerator.Unavailable error) {
                    log.warn("AI problem generation unavailable: {}", error.getMessage());
                    throw new ApiException(503, ErrorCode.SERVICE_UNAVAILABLE, "AI 出题暂不可用");
                }
            }
            if (draft == null) {
                throw new ApiException(503, ErrorCode.SERVICE_UNAVAILABLE, "AI 生成的题目未通过自测，请稍后换个知识点重试");
            }
            // 落库前最后确认一次；落库后再确认一次，命中就立刻回滚，保证「取消」不留题。
            if (isCancelled(request, actor)) {
                throw cancelled();
            }
            long problemId = save(draft, request, actor);
            if (isCancelled(request, actor)) {
                discard(problemId);
                throw cancelled();
            }
            log.info(
                    "AI problem {} generated by member {} in {} ms ({} cases)",
                    problemId,
                    actor.memberId(),
                    clock.millis() - startedAt,
                    draft.testCases().size());
            return generated(problemId, draft, actor);
        } finally {
            if (request.requestId() != null) {
                cancellations.clear(actor.memberId(), request.requestId());
            }
        }
    }

    @Override
    public AiCancelVO cancel(AiCancelRequest request, SessionPrincipal actor) {
        requireStudent(actor);
        cancellations.cancel(actor.memberId(), request.requestId());
        return new AiCancelVO(true);
    }

    private static void requireStudent(SessionPrincipal actor) {
        if (!"STUDENT".equals(actor.role()) || actor.memberId() == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
    }

    private boolean isCancelled(AiGenerateRequest request, SessionPrincipal actor) {
        return request.requestId() != null && cancellations.isCancelled(actor.memberId(), request.requestId());
    }

    private static ApiException cancelled() {
        return new ApiException(409, ErrorCode.INVALID_STATE, "题目生成已取消");
    }

    /** 取消时清掉刚落库的题：测试点与审计都一起删，不留孤儿记录。 */
    private void discard(long problemId) {
        tx.execute(status -> {
            assessmentCases.delete(Wrappers.<ProblemAssessmentTestCase>lambdaQuery()
                    .eq(ProblemAssessmentTestCase::getProblemId, problemId));
            practiceCases.delete(Wrappers.<ProblemPracticeTestCase>lambdaQuery()
                    .eq(ProblemPracticeTestCase::getProblemId, problemId));
            assessmentAudit.delete(Wrappers.<AssessmentAudit>lambdaQuery()
                    .eq(AssessmentAudit::getResourceType, "ASSESSMENT_PROBLEM")
                    .eq(AssessmentAudit::getResourceId, problemId)
                    .eq(AssessmentAudit::getAction, "AI_GENERATE_PROBLEM"));
            problems.deleteById(problemId);
            return null;
        });
        log.info("AI problem {} discarded because the student cancelled", problemId);
    }

    /** 出题接口的响应：题目 + 参考解法 + 测试点。 */
    private AiGeneratedProblemVO generated(long problemId, ProblemDraft draft, SessionPrincipal actor) {
        List<AiGeneratedTestCaseVO> testCases = new ArrayList<>();
        for (int index = 0; index < draft.testCases().size(); index++) {
            var testCase = draft.testCases().get(index);
            testCases.add(new AiGeneratedTestCaseVO(
                    index + 1,
                    testCase.input(),
                    testCase.expectedOutput(),
                    testCase.boundary()));
        }
        AssessmentProblemDetailVO problem = problemService.detail(problemId, actor);
        return new AiGeneratedProblemVO(problem, draft.referenceCode(), testCases);
    }

    /**
     * 用参考解法跑每个测试点。
     *
     * <p>走的是与正式判题同一条链路（{@link FunctionHarness} 包装 + {@link OjAdapter}），
     * 所以这一步通过，学生提交同样的解法也能通过；返回第一条失败的描述用于重试提示。
     */
    java.util.Optional<String> verify(ProblemDraft draft) {
        var signature =
                ProblemDraftParser.signature(draft.functionName(), draft.parameterTypes(), draft.returnType());
        var cases = draft.testCases();
        for (int index = 0; index < cases.size(); index++) {
            var testCase = cases.get(index);
            OjJudgeResult result;
            try {
                var arguments = FunctionHarness.parseArguments(signature, testCase.input());
                var wrapped = FunctionHarness.wrap("java", signature, arguments, draft.referenceCode());
                var expected =
                        FunctionHarness.canonicalExpected(testCase.expectedOutput(), signature.returns());
                result = adapter.judge(new OjSubmission(
                        "java", wrapped, List.of(new OjSubmission.TestCase("", expected)), draft.timeLimitMs()));
            } catch (RuntimeException error) {
                return java.util.Optional.of("第 " + (index + 1) + " 个测试点无法运行：" + error.getClass().getSimpleName());
            }
            if (result.verdict() != OjVerdict.ACCEPTED) {
                String actual = result.testCaseResults().isEmpty()
                        ? ""
                        : String.valueOf(result.testCaseResults().getFirst().actualOutput());
                return java.util.Optional.of(
                        "第 "
                                + (index + 1)
                                + " 个测试点未通过（"
                                + result.verdict()
                                + "）：输入 "
                                + abbreviate(testCase.input())
                                + "，期望 "
                                + abbreviate(testCase.expectedOutput())
                                + "，参考解法实际输出 "
                                + abbreviate(actual));
            }
        }
        return java.util.Optional.empty();
    }

    private long save(ProblemDraft draft, AiGenerateRequest input, SessionPrincipal actor) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        return tx.execute(status -> {
            AssessmentProblem row = new AssessmentProblem();
            row.setTitle(draft.title());
            row.setSummary(draft.summary());
            row.setDescription(draft.description());
            row.setInputFormat(draft.inputFormat());
            row.setOutputFormat(draft.outputFormat());
            row.setExamples(io.github.dream07code.innovationspace.common.util.Jsons.toJson(draft.examples()));
            row.setDifficulty(input.difficulty());
            row.setTags(io.github.dream07code.innovationspace.common.util.Jsons.toJson(tags(draft, input)));
            row.setTimeLimitMs(draft.timeLimitMs());
            row.setMemoryLimitKb(draft.memoryLimitKb());
            row.setAllowedLanguages(io.github.dream07code.innovationspace.common.util.Jsons.toJson(ALLOWED_LANGUAGES));
            row.setJudgeMode("FUNCTION");
            row.setFunctionName(draft.functionName());
            row.setParameterTypes(io.github.dream07code.innovationspace.common.util.Jsons.toJson(draft.parameterTypes()));
            row.setReturnType(draft.returnType());
            row.setStatus("PUBLISHED");
            row.setSource("AI");
            row.setOwnerMemberId(actor.memberId());
            row.setVersion(1L);
            row.setCreatedBy(actor.userId());
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            problems.insert(row);
            long problemId = row.getId();
            for (int index = 0; index < draft.testCases().size(); index++) {
                var testCase = draft.testCases().get(index);
                ProblemAssessmentTestCase assessmentRow = new ProblemAssessmentTestCase();
                assessmentRow.setProblemId(problemId);
                assessmentRow.setPosition(index + 1);
                assessmentRow.setInput(testCase.input());
                assessmentRow.setExpectedOutput(testCase.expectedOutput());
                assessmentRow.setCreatedAt(now);
                assessmentRow.setUpdatedAt(now);
                assessmentCases.insert(assessmentRow);
                ProblemPracticeTestCase practiceRow = new ProblemPracticeTestCase();
                practiceRow.setProblemId(problemId);
                practiceRow.setPosition(index + 1);
                practiceRow.setInput(testCase.input());
                practiceRow.setExpectedOutput(testCase.expectedOutput());
                practiceRow.setCreatedAt(now);
                practiceRow.setUpdatedAt(now);
                practiceCases.insert(practiceRow);
            }
            AssessmentAudit auditRow = new AssessmentAudit();
            auditRow.setActorUserId(actor.userId());
            auditRow.setAction("AI_GENERATE_PROBLEM");
            auditRow.setResourceType("ASSESSMENT_PROBLEM");
            auditRow.setResourceId(problemId);
            auditRow.setSummary("AI 出题：" + input.topic());
            auditRow.setResult("SUCCESS");
            auditRow.setOccurredAt(now);
            assessmentAudit.insert(auditRow);
            return problemId;
        });
    }

    /**
     * 标签：固定带「AI 生成」，再加知识点与题型，最后合并模型给的标签（去重、截断到 20 个）。
     * 「AI 生成」放第一位，题库列表的标签列一眼能看出是自动生成的题。
     */
    private static List<String> tags(ProblemDraft draft, AiGenerateRequest input) {
        var tags = new LinkedHashSet<String>();
        tags.add("AI 生成");
        addTag(tags, input.topic());
        addTag(tags, input.category());
        for (String tag : draft.tags()) {
            addTag(tags, tag);
        }
        var result = new ArrayList<String>(tags);
        return result.size() > 20 ? result.subList(0, 20) : result;
    }

    private static void addTag(Set<String> tags, String value) {
        if (value == null) {
            return;
        }
        String tag = value.strip();
        if (tag.isEmpty() || tag.length() > 40 || tags.size() >= 20) {
            return;
        }
        tags.add(tag);
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "(空)";
        }
        String text = value.replace('\n', ' ').strip();
        return text.length() <= 120 ? text : text.substring(0, 120) + "…";
    }
}
