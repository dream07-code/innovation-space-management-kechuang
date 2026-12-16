package io.github.dream07code.innovationspace.judge;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import io.github.dream07code.innovationspace.entity.AssessmentSubmission;
import io.github.dream07code.innovationspace.entity.OjJudgeResultEntity;
import io.github.dream07code.innovationspace.entity.OjTestCaseResult;
import io.github.dream07code.innovationspace.entity.ProblemAssessmentTestCase;
import io.github.dream07code.innovationspace.entity.ProblemPracticeTestCase;
import io.github.dream07code.innovationspace.judge.adapter.OjAdapter;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentResultMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionMapper;
import io.github.dream07code.innovationspace.mapper.OjJudgeResultEntityMapper;
import io.github.dream07code.innovationspace.mapper.OjTestCaseResultMapper;
import io.github.dream07code.innovationspace.mapper.ProblemAssessmentTestCaseMapper;
import io.github.dream07code.innovationspace.mapper.ProblemPracticeTestCaseMapper;
import io.github.dream07code.innovationspace.service.AssessmentEvaluationService;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OJ 判题 worker：异步消费提交、调判题后端、落判题结果并触发计分。
 *
 * <p>判题输入（提交 + 代码 + 题目配置）与测试点清单一次查出；判题汇总/成绩初写走
 * upsert（两表对 submission_id 均有唯一键）；函数式判题把每个测试点参数嵌进入口代码单独执行。
 */
@Service
public class AssessmentJudgeWorker {
    private static final Logger log = LoggerFactory.getLogger(AssessmentJudgeWorker.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AssessmentSubmissionMapper submissions;
    private final AssessmentProblemMapper problems;
    private final ProblemAssessmentTestCaseMapper assessmentTestCases;
    private final ProblemPracticeTestCaseMapper practiceTestCases;
    private final OjJudgeResultEntityMapper judgeResults;
    private final OjTestCaseResultMapper judgeCaseResults;
    private final AssessmentResultMapper results;
    private final AssessmentAuditMapper audits;
    private final OjAdapter adapter;
    private final Clock clock;
    private final AssessmentEvaluationService evaluations;
    private final TransactionTemplate tx;
    private final ThreadPoolExecutor executor;
    /** 已提交到当前进程判题执行器、尚未结束的提交，避免恢复扫描重复入队。 */
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    public AssessmentJudgeWorker(
            AssessmentSubmissionMapper submissions,
            AssessmentProblemMapper problems,
            ProblemAssessmentTestCaseMapper assessmentTestCases,
            ProblemPracticeTestCaseMapper practiceTestCases,
            OjJudgeResultEntityMapper judgeResults,
            OjTestCaseResultMapper judgeCaseResults,
            AssessmentResultMapper results,
            AssessmentAuditMapper audits,
            OjAdapter adapter,
            Clock clock,
            AssessmentEvaluationService evaluations,
            PlatformTransactionManager transactions) {
        this.submissions = submissions;
        this.problems = problems;
        this.assessmentTestCases = assessmentTestCases;
        this.practiceTestCases = practiceTestCases;
        this.judgeResults = judgeResults;
        this.judgeCaseResults = judgeCaseResults;
        this.results = results;
        this.audits = audits;
        this.adapter = adapter;
        this.clock = clock;
        this.evaluations = evaluations;
        this.tx = new TransactionTemplate(transactions);
        this.executor =
                new ThreadPoolExecutor(
                        2,
                        2,
                        0L,
                        TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(256),
                        Executors.defaultThreadFactory(),
                        new ThreadPoolExecutor.AbortPolicy());
    }

    /**
     * 将提交交给有界判题线程池。
     *
     * <p>队列满时不再把提交直接标成失败：提交已持久化为 RECEIVED，保留在库里等
     * {@link #recoverPending()} 在容量释放后继续消费，进程重启也不会丢失。
     */
    public void enqueue(long submissionId) {
        tryEnqueue(submissionId);
    }

    private boolean tryEnqueue(long submissionId) {
        if (!inFlight.add(submissionId)) {
            return false;
        }
        try {
            executor.execute(
                    () -> {
                        try {
                            judge(submissionId);
                        } catch (RuntimeException error) {
                            log.warn(
                                    "Submission {} judge task failed, leaving it for recovery: {}",
                                    submissionId,
                                    error.getClass().getSimpleName());
                        } finally {
                            inFlight.remove(submissionId);
                        }
                    });
            return true;
        } catch (RejectedExecutionException error) {
            inFlight.remove(submissionId);
            log.warn(
                    "Judge queue is full; submission {} remains RECEIVED for recovery",
                    submissionId);
            return false;
        }
    }

    /**
     * 扫描数据库中尚未完成判题的提交（RECEIVED / JUDGING）并补入队列。
     *
     * <p>启动后立即调用一次，此后由调度任务周期性调用：既兜住进程重启时内存队列里
     * 尚未执行的提交，也兜住队列满时被暂时拒绝的提交。
     */
    public int recoverPending() {
        var pending =
                submissions.selectList(
                        Wrappers.<AssessmentSubmission>lambdaQuery()
                                .select(AssessmentSubmission::getId)
                                .in(AssessmentSubmission::getStatus, "RECEIVED", "JUDGING")
                                .orderByAsc(AssessmentSubmission::getSubmittedAt)
                                .orderByAsc(AssessmentSubmission::getId)
                                .last("LIMIT 500"));
        int enqueued = 0;
        for (var row : pending) {
            if (row.getId() != null && tryEnqueue(row.getId())) {
                enqueued++;
            }
        }
        return enqueued;
    }

    private void judge(long submissionId) {
        var row = submissions.selectJudgeInput(submissionId);
        if (row == null) {
            return;
        }
        if (!"RECEIVED".equals(row.status()) && !"JUDGING".equals(row.status())) {
            return;
        }
        submissions.update(
                null,
                Wrappers.<AssessmentSubmission>lambdaUpdate()
                        .set(AssessmentSubmission::getUpdatedAt, nowUtc())
                        .eq(AssessmentSubmission::getId, submissionId));

        boolean functionMode = "FUNCTION".equals(row.judgeMode());
        int timeLimitMs = timeLimitOf(row.timeLimitMs());
        List<OjSubmission.TestCase> testCases =
                loadAssessmentTestCases(
                        row.problemId(), functionMode ? signature(row) : null);
        OjJudgeResult result;
        try {
            String language = row.language();
            String code = row.codeText();
            result =
                    functionMode
                            ? judgeFunction(signature(row), language, code, testCases, timeLimitMs)
                            : adapter.judge(new OjSubmission(language, code, testCases, timeLimitMs));
        } catch (RuntimeException error) {
            log.warn(
                    "Submission {} judge request failed: {}",
                    submissionId,
                    error.getClass().getSimpleName());
            result = internalResult(testCases);
        }
        if (result.verdict() == OjVerdict.INTERNAL_ERROR) {
            log.warn(
                    "Submission {} judged INTERNAL_ERROR across {} test cases; check OJ provider logs",
                    submissionId,
                    result.totalTestCases());
        }
        persist(submissionId, result, testCases);
        evaluations.evaluateAfterJudge(submissionId);
    }

    /**
     * 函数式判题：每个测试点把参数嵌进入口代码单独提交，再把逐点结果合并成一次判题结果。
     * 这样不需要引入额外的 stdin 解析协议，各语言只要生成字面量即可。
     */
    private OjJudgeResult judgeFunction(
            FunctionHarness.Signature signature,
            String language,
            String code,
            List<OjSubmission.TestCase> testCases,
            int timeLimitMs) {
        var results = new ArrayList<OjJudgeResult.TestCaseResult>();
        int passed = 0;
        int maxTimeMs = 0;
        int maxMemoryKb = 0;
        OjVerdict verdict = OjVerdict.ACCEPTED;
        String safeError = null;
        for (int index = 0; index < testCases.size(); index++) {
            var testCase = testCases.get(index);
            String wrapped;
            try {
                JsonNode arguments = FunctionHarness.parseArguments(signature, testCase.input());
                wrapped = FunctionHarness.wrap(language, signature, arguments, code);
            } catch (IllegalArgumentException error) {
                log.warn("Submission test case #{} has invalid arguments: {}", index + 1, error.getMessage());
                return internalResult(testCases);
            }
            var single =
                    adapter.judge(
                            new OjSubmission(
                                    language,
                                    wrapped,
                                    List.of(new OjSubmission.TestCase("", testCase.expectedOutput())),
                                    timeLimitMs));
            if (single.verdict() == OjVerdict.INTERNAL_ERROR) {
                return internalResult(testCases);
            }
            var one =
                    single.testCaseResults().isEmpty()
                            ? new OjJudgeResult.TestCaseResult(1, single.verdict(), single.timeMs(), single.memoryKb(), single.safeError())
                            : single.testCaseResults().getFirst();
            results.add(
                    new OjJudgeResult.TestCaseResult(
                            index + 1,
                            one.verdict(),
                            one.timeMs(),
                            one.memoryKb(),
                            one.safeError(),
                            one.actualOutput()));
            if (one.verdict() == OjVerdict.ACCEPTED) {
                passed++;
            } else if (verdict == OjVerdict.ACCEPTED) {
                verdict = one.verdict();
                safeError = one.safeError();
            }
            maxTimeMs = Math.max(maxTimeMs, one.timeMs());
            maxMemoryKb = Math.max(maxMemoryKb, one.memoryKb());
        }
        return new OjJudgeResult(
                verdict, passed, testCases.size(), maxTimeMs, maxMemoryKb, safeError, results);
    }

    private FunctionHarness.Signature signature(AssessmentSubmissionMapper.JudgeInputRow row) {
        return signature(row.functionName(), row.parameterTypes(), row.returnType());
    }

    private FunctionHarness.Signature signature(AssessmentProblem problem) {
        return signature(problem.getFunctionName(), problem.getParameterTypes(), problem.getReturnType());
    }

    private FunctionHarness.Signature signature(String functionName, String parameterTypes, String returnType) {
        List<String> parameters = List.of();
        if (parameterTypes != null) {
            try {
                parameters = JSON.readValue(parameterTypes, List.class);
            } catch (RuntimeException error) {
                parameters = List.of();
            }
        }
        return FunctionHarness.signature(
                String.valueOf(functionName), parameters, String.valueOf(returnType));
    }

    private void persist(long submissionId, OjJudgeResult result, List<OjSubmission.TestCase> testCases) {
        LocalDateTime now = nowUtc();
        boolean internal = result.verdict() == OjVerdict.INTERNAL_ERROR;
        tx.execute(
                status -> {
                    persistJudgeSummary(submissionId, result, internal, now);
                    persistTestCaseResults(submissionId, result.testCaseResults(), testCases, now);
                    return null;
                });
    }

    private void persistJudgeSummary(
            long submissionId, OjJudgeResult result, boolean internal, LocalDateTime now) {
        judgeResults.upsertJudgeResult(
                submissionId,
                result.verdict().name(),
                result.passedTestCases(),
                result.totalTestCases(),
                result.timeMs(),
                result.memoryKb(),
                result.safeError(),
                now);
        results.upsertPendingResult(
                submissionId,
                result.verdict().name(),
                result.passedTestCases(),
                result.totalTestCases(),
                result.timeMs(),
                result.memoryKb(),
                internal ? "NEEDS_REVIEW" : "PENDING",
                now);
        submissions.update(
                null,
                Wrappers.<AssessmentSubmission>lambdaUpdate()
                        .set(AssessmentSubmission::getStatus, internal ? "FAILED" : "JUDGED")
                        .set(AssessmentSubmission::getUpdatedAt, now)
                        .setSql("version = version + 1")
                        .eq(AssessmentSubmission::getId, submissionId));
        audit(
                submissionId,
                internal ? "OJ_JUDGE_FAILED" : "OJ_JUDGED",
                internal ? "Submission judge failed" : "Submission judged",
                internal ? "FAILED" : "SUCCESS",
                result.verdict().name(),
                now);
    }

    private void persistTestCaseResults(
            long submissionId,
            List<OjJudgeResult.TestCaseResult> testCaseResults,
            List<OjSubmission.TestCase> testCases,
            LocalDateTime now) {
        judgeCaseResults.delete(
                Wrappers.<OjTestCaseResult>lambdaQuery()
                        .eq(OjTestCaseResult::getSubmissionId, submissionId));
        for (var result : testCaseResults) {
            int index = result.position() - 1;
            var testCase = index >= 0 && index < testCases.size() ? testCases.get(index) : null;
            var row = new OjTestCaseResult();
            row.setSubmissionId(submissionId);
            row.setPosition(result.position());
            row.setVerdict(result.verdict().name());
            row.setTimeMs(result.timeMs());
            row.setMemoryKb(result.memoryKb());
            row.setSafeError(result.safeError());
            row.setInputPreview(testCase == null ? null : truncate(testCase.input()));
            row.setActualOutput(truncate(result.actualOutput()));
            row.setExpectedOutput(testCase == null ? null : truncate(testCase.expectedOutput()));
            row.setCreatedAt(now);
            judgeCaseResults.insert(row);
        }
    }

    /** 结果对照只保留前 2000 字符，避免把大输出写进接口响应和日志。 */
    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 2000 ? value : value.substring(0, 2000);
    }

    public OjJudgeResult practice(long problemId, String language, String code) {
        var problem = problems.selectById(problemId);
        boolean functionMode = problem != null && "FUNCTION".equals(problem.getJudgeMode());
        var signature = functionMode ? signature(problem) : null;
        int timeLimitMs = problem == null ? 0 : timeLimitOf(problem.getTimeLimitMs());
        List<OjSubmission.TestCase> testCases = loadPracticeTestCases(problemId, signature);
        try {
            return functionMode
                    ? judgeFunction(signature, language, code, testCases, timeLimitMs)
                    : adapter.judge(new OjSubmission(language, code, testCases, timeLimitMs));
        } catch (RuntimeException error) {
            return internalResult(testCases);
        }
    }

    /**
     * 正式考核做题时的试运行：从正式考核测试点里随机抽 1 个执行当前代码。
     *
     * <p>只做一次独立判题，不写提交记录、判题结果或成绩；返回的测试点输入与输出
     * 用于学生自查，因此调用方必须限制频率，避免被用来穷举全部测试点。
     */
    public TrialRun trial(long problemId, String language, String code) {
        var problem = problems.selectById(problemId);
        boolean functionMode = problem != null && "FUNCTION".equals(problem.getJudgeMode());
        var signature = functionMode ? signature(problem) : null;
        int timeLimitMs = problem == null ? 0 : timeLimitOf(problem.getTimeLimitMs());
        List<OjSubmission.TestCase> testCases = loadAssessmentTestCases(problemId, signature);
        if (testCases.isEmpty()) {
            return new TrialRun(null, null);
        }
        var testCase = testCases.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(testCases.size()));
        OjJudgeResult single;
        try {
            single =
                    functionMode
                            ? judgeFunction(signature, language, code, List.of(testCase), timeLimitMs)
                            : adapter.judge(new OjSubmission(language, code, List.of(testCase), timeLimitMs));
        } catch (RuntimeException error) {
            log.warn(
                    "Trial run failed for problem {}: {}", problemId, error.getClass().getSimpleName());
            single = internalResult(List.of(testCase));
        }
        var one =
                single.testCaseResults().isEmpty()
                        ? new OjJudgeResult.TestCaseResult(
                                1, single.verdict(), single.timeMs(), single.memoryKb(), single.safeError())
                        : single.testCaseResults().getFirst();
        return new TrialRun(testCase, one);
    }

    /** 试运行结果：测试点与它在判题机上的单点结果；测试点为空时两者都为 null。 */
    public record TrialRun(OjSubmission.TestCase testCase, OjJudgeResult.TestCaseResult result) {}

    private List<OjSubmission.TestCase> loadAssessmentTestCases(
            long problemId, FunctionHarness.Signature signature) {
        return toTestCases(
                assessmentTestCases.selectList(
                        Wrappers.<ProblemAssessmentTestCase>lambdaQuery()
                                .eq(ProblemAssessmentTestCase::getProblemId, problemId)
                                .orderByAsc(ProblemAssessmentTestCase::getPosition)),
                signature);
    }

    private List<OjSubmission.TestCase> loadPracticeTestCases(
            long problemId, FunctionHarness.Signature signature) {
        var result = new ArrayList<OjSubmission.TestCase>();
        for (var row :
                practiceTestCases.selectList(
                        Wrappers.<ProblemPracticeTestCase>lambdaQuery()
                                .eq(ProblemPracticeTestCase::getProblemId, problemId)
                                .orderByAsc(ProblemPracticeTestCase::getPosition))) {
            String expected = String.valueOf(row.getExpectedOutput());
            result.add(
                    new OjSubmission.TestCase(
                            String.valueOf(row.getInput()),
                            signature == null
                                    ? expected
                                    : FunctionHarness.canonicalExpected(expected, signature.returns())));
        }
        return result;
    }

    private List<OjSubmission.TestCase> toTestCases(
            List<ProblemAssessmentTestCase> rows, FunctionHarness.Signature signature) {
        var result = new ArrayList<OjSubmission.TestCase>();
        for (var row : rows) {
            String expected = String.valueOf(row.getExpectedOutput());
            result.add(
                    new OjSubmission.TestCase(
                            String.valueOf(row.getInput()),
                            signature == null
                                    ? expected
                                    : FunctionHarness.canonicalExpected(expected, signature.returns())));
        }
        return result;
    }

    private List<OjSubmission.TestCase> loadAssessmentTestCasesForSubmission(long submissionId) {
        var result = new ArrayList<OjSubmission.TestCase>();
        for (var row : submissions.selectAssessmentTestCasesForSubmission(submissionId)) {
            String expected = String.valueOf(row.expectedOutput());
            boolean functionMode = "FUNCTION".equals(row.judgeMode());
            result.add(
                    new OjSubmission.TestCase(
                            String.valueOf(row.input()),
                            functionMode
                                    ? FunctionHarness.canonicalExpected(
                                            expected,
                                            FunctionHarness.ValueType.parse(String.valueOf(row.returnType())))
                                    : expected));
        }
        return result;
    }

    /** 题目未配置时限时返回 0，交给判题后端用默认值。 */
    private static int timeLimitOf(Integer value) {
        return value != null && value > 0 ? value : 0;
    }

    private static OjJudgeResult internalResult(List<OjSubmission.TestCase> testCases) {
        return new OjJudgeResult(
                OjVerdict.INTERNAL_ERROR,
                0,
                testCases.size(),
                0,
                0,
                "synthetic internal judge failure",
                unavailableResults(testCases));
    }

    private static List<OjJudgeResult.TestCaseResult> unavailableResults(
            List<OjSubmission.TestCase> testCases) {
        var results = new ArrayList<OjJudgeResult.TestCaseResult>();
        for (int index = 0; index < testCases.size(); index++) {
            results.add(
                    new OjJudgeResult.TestCaseResult(
                            index + 1, OjVerdict.INTERNAL_ERROR, 0, 0, "synthetic judge unavailable"));
        }
        return results;
    }

    private void audit(
            long submissionId,
            String action,
            String summary,
            String result,
            String verdict,
            LocalDateTime now) {
        var row = new AssessmentAudit();
        row.setActorUserId(null);
        row.setAction(action);
        row.setResourceType("SUBMISSION");
        row.setResourceId(submissionId);
        row.setDetail("{\"verdict\":\"" + verdict + "\"}");
        row.setSummary(summary);
        row.setResult(result);
        row.setOccurredAt(now);
        audits.insert(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
