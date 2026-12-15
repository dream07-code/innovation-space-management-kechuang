package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.Jsons;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.dto.ProblemCreateRequest;
import io.github.dream07code.innovationspace.dto.ProblemExampleRequest;
import io.github.dream07code.innovationspace.dto.ProblemRunRequest;
import io.github.dream07code.innovationspace.dto.ProblemTestCaseRequest;
import io.github.dream07code.innovationspace.dto.ProblemUpdateRequest;
import io.github.dream07code.innovationspace.dto.ProblemVersionRequest;
import io.github.dream07code.innovationspace.ai.scoring.SubmissionReportAi;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import io.github.dream07code.innovationspace.entity.AssessmentItem;
import io.github.dream07code.innovationspace.entity.AssessmentSubmission;
import io.github.dream07code.innovationspace.entity.ProblemAssessmentTestCase;
import io.github.dream07code.innovationspace.entity.ProblemPracticeAttempt;
import io.github.dream07code.innovationspace.entity.ProblemPracticeTestCase;
import io.github.dream07code.innovationspace.enums.ProblemStatus;
import io.github.dream07code.innovationspace.judge.AssessmentJudgeWorker;
import io.github.dream07code.innovationspace.judge.FunctionHarness;
import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.judge.OjVerdict;
import io.github.dream07code.innovationspace.mapper.AssessmentItemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionMapper;
import io.github.dream07code.innovationspace.mapper.ProblemAssessmentTestCaseMapper;
import io.github.dream07code.innovationspace.mapper.ProblemPracticeAttemptMapper;
import io.github.dream07code.innovationspace.mapper.ProblemPracticeTestCaseMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.service.support.AssessmentStatePolicy;
import io.github.dream07code.innovationspace.vo.AssessmentProblemDetailVO;
import io.github.dream07code.innovationspace.vo.JudgeCaseResultVO;
import io.github.dream07code.innovationspace.vo.JudgeRunVO;
import io.github.dream07code.innovationspace.vo.PracticeAttemptDetailVO;
import io.github.dream07code.innovationspace.vo.ProblemExampleVO;
import io.github.dream07code.innovationspace.vo.ProblemImportErrorVO;
import io.github.dream07code.innovationspace.vo.ProblemImportResultVO;
import io.github.dream07code.innovationspace.vo.ProblemPracticeTestCaseSetVO;
import io.github.dream07code.innovationspace.vo.ProblemTestCaseSetVO;
import io.github.dream07code.innovationspace.vo.ProblemTestCaseVO;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AssessmentProblemServiceImpl implements AssessmentProblemService {

    private static final Logger LOG = LoggerFactory.getLogger(AssessmentProblemServiceImpl.class);

    private static final int IMPORT_MAX_BYTES = 5 * 1024 * 1024;
    private static final Set<String> LANGUAGES = Set.of("java", "python", "cpp", "javascript", "go", "rust");
    private static final int TRIAL_PER_MINUTE = 10;
    /** 练习失败用例快照上限：与批改报告展示的失败用例条数一致（最多 3 条）。 */
    private static final int SNAPSHOT_MAX_FAILED_CASES = 3;
    /** 快照单字段上限：报告给模型的输入本就会再截断到 500 字符，这里只防超长测试点撑爆行。 */
    private static final int SNAPSHOT_MAX_FIELD_CHARS = 1000;

    private final AssessmentProblemMapper problems;
    private final ProblemAssessmentTestCaseMapper assessmentCases;
    private final ProblemPracticeTestCaseMapper practiceCases;
    private final ProblemPracticeAttemptMapper attempts;
    private final AssessmentItemMapper items;
    private final AssessmentSubmissionMapper submissions;
    private final io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper assessmentAudit;
    private final IdempotencyService idempotency;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final AssessmentJudgeWorker judgeWorker;
    private final AssessmentStatePolicy states = new AssessmentStatePolicy();
    private final JsonMapper json = JsonMapper.builder().build();

    /** 每个成员最近一分钟的试运行时间戳，防止借试运行穷举正式测试点。 */
    private final Map<Long, ArrayDeque<Instant>> trialWindows = new ConcurrentHashMap<>();

    public AssessmentProblemServiceImpl(
            AssessmentProblemMapper problems,
            ProblemAssessmentTestCaseMapper assessmentCases,
            ProblemPracticeTestCaseMapper practiceCases,
            ProblemPracticeAttemptMapper attempts,
            AssessmentItemMapper items,
            AssessmentSubmissionMapper submissions,
            io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper assessmentAudit,
            IdempotencyService idempotency,
            Clock clock,
            PlatformTransactionManager manager,
            AssessmentJudgeWorker judgeWorker) {
        this.problems = problems;
        this.assessmentCases = assessmentCases;
        this.practiceCases = practiceCases;
        this.attempts = attempts;
        this.items = items;
        this.submissions = submissions;
        this.assessmentAudit = assessmentAudit;
        this.idempotency = idempotency;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
        this.judgeWorker = judgeWorker;
    }

    // ---- 建题 / 批量导入 ----

    @Override
    public IdempotentResponse<AssessmentProblemDetailVO> create(
            ProblemCreateRequest request, SessionPrincipal actor, String key) {
        requireManage(actor);
        validateCreate(request);
        return idempotency.execute(actor, "POST", "/api/v1/assessment-problems", key, request, () ->
                tx.execute(status -> {
                    long id = insertProblem(request, actor);
                    saveAssessmentTestCases(id, request.assessmentTestCases());
                    savePracticeTestCases(id, request.practiceTestCases());
                    audit(actor, "ASSESSMENT_PROBLEM_CREATED", id);
                    return new IdempotentResponse<>(201, ApiResponse.success(detailEntity(id)));
                }));
    }

    @Override
    public IdempotentResponse<ProblemImportResultVO> importProblems(
            Map<String, Object> request, SessionPrincipal actor, String key) {
        requireManage(actor);
        String requestJson = json.writeValueAsString(request);
        return idempotency.execute(actor, "POST", "/api/v1/assessment-problems/import", key, request, () -> {
            List<ProblemImportErrorVO> errors = validateImportRequest(request, requestJson);
            if (!errors.isEmpty()) {
                // 导入校验失败不是标准失败形态：data 里要带逐条错误清单给前端定位。
                return new IdempotentResponse<>(400, new ApiResponse<>(
                        ErrorCode.INVALID_REQUEST.name(), "Import validation failed",
                        new io.github.dream07code.innovationspace.vo.ProblemImportResultVO(0, List.of(), errors)));
            }
            @SuppressWarnings("unchecked")
            List<Object> problemList = (List<Object>) request.get("problems");
            return tx.execute(status -> {
                var ids = new ArrayList<String>();
                for (Object item : problemList) {
                    @SuppressWarnings("unchecked")
                    var problem = (Map<String, Object>) item;
                    ProblemCreateRequest one = toCreateRequest(problem);
                    long id = insertProblem(one, actor);
                    saveAssessmentTestCases(id, one.assessmentTestCases());
                    savePracticeTestCases(id, one.practiceTestCases());
                    audit(actor, "ASSESSMENT_PROBLEM_IMPORTED", id);
                    ids.add(String.valueOf(id));
                }
                return new IdempotentResponse<>(201, ApiResponse.success(
                        new io.github.dream07code.innovationspace.vo.ProblemImportResultVO(ids.size(), ids, List.of())));
            });
        });
    }

    // ---- 查询 ----

    @Override
    public AssessmentProblemDetailVO detail(long id, SessionPrincipal actor) {
        AssessmentProblem row = row(id);
        requireVisible(actor, row);
        return toDetail(row);
    }

    @Override
    public Map<String, Object> get(long id, SessionPrincipal actor) {
        // 旧形态过渡出口：提交报告与助教还在用 Map 版详情。
        return json.convertValue(detail(id, actor), new tools.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {
        });
    }

    @Override
    public PageResult<AssessmentProblemDetailVO> list(
            SessionPrincipal actor,
            int page,
            int size,
            boolean mine,
            String keyword,
            String status,
            String difficulty,
            String ids) {
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        if (mine && actor.memberId() == null) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, "mine requires a member");
        }
        boolean studentMode = "STUDENT".equals(actor.role());
        if (!studentMode) {
            requireManage(actor);
        }
        List<Long> idFilter = parseIds(ids);
        List<String> terms = keyword == null || keyword.isBlank() ? List.of() : List.of(keyword.trim());

        Page<AssessmentProblem> result = runListPage(
                actor, page, size, mine, status, difficulty, idFilter, terms);
        // 题型名与题库标题不一致时（如学生搜「计数质数」而题目叫「统计质数个数」），
        // 整词搜不到就退回二元组模糊匹配，保证搜全库而不是只搜到同名词。
        if (result.getTotal() == 0 && terms.size() == 1 && terms.getFirst().length() >= 3) {
            result = runListPage(actor, page, size, mine, status, difficulty, idFilter, bigrams(terms.getFirst()));
        }
        List<AssessmentProblemDetailVO> items = result.getRecords().stream().map(this::toDetail).toList();
        return PageResult.of(items, page, size, result.getTotal());
    }

    private Page<AssessmentProblem> runListPage(
            SessionPrincipal actor,
            int page,
            int size,
            boolean mine,
            String status,
            String difficulty,
            List<Long> idFilter,
            List<String> terms) {
        boolean studentMode = "STUDENT".equals(actor.role());
        String effectiveStatus = studentMode || status == null || status.isBlank() ? null : status;
        return problems.selectProblemPage(
                Page.of(page, size),
                studentMode,
                mine,
                actor.memberId(),
                effectiveStatus,
                difficulty == null || difficulty.isBlank() ? null : difficulty,
                idFilter.isEmpty() ? null : idFilter,
                terms.isEmpty() ? null : terms);
    }

    /** 解析逗号分隔的题目 id（十进制、去重、最多 100 个）；空串返回空列表，格式非法直接 400。 */
    private static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        var out = new LinkedHashSet<Long>();
        for (String part : raw.split(",")) {
            String token = part.trim();
            if (token.isEmpty() || !token.matches("\\d{1,9}")) {
                throw bad();
            }
            out.add(Long.parseLong(token));
            if (out.size() > 100) {
                throw bad();
            }
        }
        return List.copyOf(out);
    }

    /** 「计数质数」这类多字词拆成二元组，任一命中即可。 */
    private static List<String> bigrams(String keyword) {
        var grams = new LinkedHashSet<String>();
        for (int i = 0; i + 2 <= keyword.length(); i++) {
            grams.add(keyword.substring(i, i + 2));
        }
        return List.copyOf(grams);
    }

    // ---- 修改 / 退役 / 删除 ----

    @Override
    public AssessmentProblemDetailVO update(long id, ProblemUpdateRequest request, SessionPrincipal actor) {
        validateUpdate(request);
        requireManage(actor);
        long version = requireVersion(request.version());
        return tx.execute(status -> {
            AssessmentProblem before = locked(id);
            if (!"DRAFT".equals(before.getStatus())) {
                throw new ApiException(409, ErrorCode.INVALID_STATE);
            }
            if (version != before.getVersion()) {
                throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
            }
            String effectiveMode = request.isJudgeModeProvided()
                    ? judgeMode(request.getJudgeMode())
                    : before.getJudgeMode();
            // 禁止把题目切换成命令行读写；存量 STDIO 题显式保持原模式视为未变更。
            if ("STDIO".equals(effectiveMode) && !"STDIO".equals(before.getJudgeMode())) {
                throw bad();
            }
            if ("FUNCTION".equals(effectiveMode)) {
                String effectiveName = request.isFunctionNameProvided() ? request.getFunctionName() : before.getFunctionName();
                List<String> effectiveParams = request.isParameterTypesProvided()
                        ? request.getParameterTypes()
                        : Jsons.toStringList(before.getParameterTypes());
                String effectiveReturn = request.isReturnTypeProvided() ? request.getReturnType() : before.getReturnType();
                FunctionHarness.Signature signature =
                        signatureFor(effectiveMode, effectiveName, effectiveParams, effectiveReturn);
                if (request.isAssessmentTestCasesProvided()) {
                    validateFunctionTestCases(signature, request.getAssessmentTestCases(), true);
                } else if (request.isJudgeModeProvided()) {
                    throw bad(); // 切换为函数模式时必须同时提交测试点
                }
                if (request.isPracticeTestCasesProvided()) {
                    validateFunctionTestCases(signature, request.getPracticeTestCases(), false);
                }
            }
            AssessmentProblem changes = new AssessmentProblem();
            changes.setId(id);
            if (request.isTitleProvided()) changes.setTitle(request.getTitle());
            if (request.isSummaryProvided()) changes.setSummary(request.getSummary());
            if (request.isDescriptionProvided()) changes.setDescription(request.getDescription());
            if (request.isInputFormatProvided()) changes.setInputFormat(request.getInputFormat());
            if (request.isOutputFormatProvided()) changes.setOutputFormat(request.getOutputFormat());
            if (request.isExamplesProvided()) changes.setExamples(Jsons.toJson(examples(request.getExamples())));
            if (request.isDifficultyProvided()) changes.setDifficulty(request.getDifficulty());
            if (request.isTagsProvided()) changes.setTags(Jsons.toJson(tags(request.getTags())));
            if (request.isTimeLimitMsProvided()) changes.setTimeLimitMs(request.getTimeLimitMs());
            if (request.isMemoryLimitKbProvided()) changes.setMemoryLimitKb(request.getMemoryLimitKb());
            if (request.isAllowedLanguagesProvided()) changes.setAllowedLanguages(Jsons.toJson(languages(request.getAllowedLanguages())));
            if (request.isJudgeModeProvided()) {
                String mode = judgeMode(request.getJudgeMode());
                changes.setJudgeMode(mode);
                changes.setFunctionName(functionNameOrNull(mode, request.getFunctionName()));
                changes.setParameterTypes(parameterTypesJson(mode, request.getParameterTypes()));
                changes.setReturnType(returnTypeOrNull(mode, request.getReturnType()));
            } else {
                if (request.isFunctionNameProvided()) changes.setFunctionName(functionName(request.getFunctionName()));
                if (request.isParameterTypesProvided()) changes.setParameterTypes(Jsons.toJson(parameterTypeValues(request.getParameterTypes())));
                if (request.isReturnTypeProvided()) changes.setReturnType(returnTypeValue(request.getReturnType()));
            }
            changes.setVersion(before.getVersion() + 1);
            changes.setUpdatedAt(nowUtc());
            problems.updateById(changes);
            if (request.isAssessmentTestCasesProvided()) {
                assessmentCases.delete(Wrappers.<ProblemAssessmentTestCase>lambdaQuery()
                        .eq(ProblemAssessmentTestCase::getProblemId, id));
                saveAssessmentTestCases(id, request.getAssessmentTestCases());
            }
            if (request.isPracticeTestCasesProvided()) {
                practiceCases.delete(Wrappers.<ProblemPracticeTestCase>lambdaQuery()
                        .eq(ProblemPracticeTestCase::getProblemId, id));
                savePracticeTestCases(id, request.getPracticeTestCases());
            }
            audit(actor, "ASSESSMENT_PROBLEM_UPDATED", id);
            return detailEntity(id);
        });
    }

    @Override
    public IdempotentResponse<AssessmentProblemDetailVO> retire(
            long id, ProblemVersionRequest request, SessionPrincipal actor, String key) {
        long version = requireVersion(request.version());
        return idempotency.execute(actor, "POST", "/api/v1/assessment-problems/" + id + "/retire", key, request, () ->
                tx.execute(status -> {
                    AssessmentProblem before = locked(id);
                    requireManage(actor);
                    ProblemStatus current = ProblemStatus.valueOf(before.getStatus());
                    if (!states.canTransition(current, ProblemStatus.RETIRED)) {
                        throw new ApiException(409, ErrorCode.INVALID_STATE);
                    }
                    if (version != before.getVersion()) {
                        throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                    }
                    before.setStatus("RETIRED");
                    before.setVersion(before.getVersion() + 1);
                    before.setUpdatedAt(nowUtc());
                    problems.updateById(before);
                    audit(actor, "ASSESSMENT_PROBLEM_RETIRED", id);
                    return new IdempotentResponse<>(200, ApiResponse.success(detailEntity(id)));
                }));
    }

    /**
     * 物理删除未被引用的题目。被考核条目引用或已有提交记录的题目返回 409 PROBLEM_IN_USE，
     * 只能退役；测试点两表随外键级联清理。成功后资源已不存在，data 为 null。
     */
    @Override
    public IdempotentResponse<AssessmentProblemDetailVO> delete(
            long id, ProblemVersionRequest request, SessionPrincipal actor, String key) {
        long version = requireVersion(request.version());
        return idempotency.execute(actor, "POST", "/api/v1/assessment-problems/" + id + "/delete", key, request, () ->
                tx.execute(status -> {
                    AssessmentProblem before = locked(id);
                    requireManage(actor);
                    if (version != before.getVersion()) {
                        throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                    }
                    if (referenced(id)) {
                        throw new ApiException(409, ErrorCode.PROBLEM_IN_USE);
                    }
                    problems.deleteById(id);
                    audit(actor, "ASSESSMENT_PROBLEM_DELETED", id);
                    return new IdempotentResponse<>(200, ApiResponse.success(null));
                }));
    }

    private boolean referenced(long id) {
        Long itemCount = items.selectCount(Wrappers.<AssessmentItem>lambdaQuery()
                .eq(AssessmentItem::getProblemId, id));
        Long submissionCount = submissions.selectCount(Wrappers.<AssessmentSubmission>lambdaQuery()
                .eq(AssessmentSubmission::getProblemId, id));
        return (itemCount != null && itemCount > 0) || (submissionCount != null && submissionCount > 0);
    }

    // ---- 测试点 ----

    @Override
    public ProblemTestCaseSetVO testCases(long id, SessionPrincipal actor) {
        requireManage(actor);
        row(id);
        return new ProblemTestCaseSetVO(
                readAssessmentTestCases(id),
                readPracticeTestCases(id));
    }

    @Override
    public ProblemPracticeTestCaseSetVO practiceTestCases(long id, SessionPrincipal actor) {
        requireStudent(actor);
        AssessmentProblem row = row(id);
        // 练习入口同样只对本人可见：别拿 id 直接刷别人的 AI 专属题。
        requireVisible(actor, row);
        return new ProblemPracticeTestCaseSetVO(readPracticeTestCases(id));
    }

    // ---- 练习 / 试运行 ----

    @Override
    public JudgeRunVO practiceRun(long id, ProblemRunRequest request, SessionPrincipal actor) {
        requireStudent(actor);
        AssessmentProblem row = row(id);
        requireVisible(actor, row);
        List<ProblemTestCaseVO> practiceTestCaseList = readPracticeTestCases(id);
        if (practiceTestCaseList.isEmpty()) {
            // 本题没有单独配置练习测试点：退回随机 1 个正式测试点，避免成员看到空结果。
            if (!allowTrial(actor)) {
                throw new ApiException(429, ErrorCode.RATE_LIMITED);
            }
            return trialResult(id, request.language(), request.code());
        }
        OjJudgeResult result = judgeWorker.practice(id, request.language(), request.code());
        Long attemptId =
                recordPracticeAttempt(
                        id, actor.memberId(), request.language(), request.code(), result, practiceTestCaseList);
        List<JudgeCaseResultVO> details = new ArrayList<>();
        for (var testCaseResult : result.testCaseResults()) {
            int index = testCaseResult.position() - 1;
            if (index < 0 || index >= practiceTestCaseList.size()) {
                continue;
            }
            ProblemTestCaseVO testCase = practiceTestCaseList.get(index);
            details.add(new JudgeCaseResultVO(
                    testCaseResult.position(),
                    testCase.input(),
                    testCase.expectedOutput(),
                    testCaseResult.actualOutput(),
                    testCaseResult.verdict().name(),
                    testCaseResult.timeMs(),
                    testCaseResult.memoryKb(),
                    testCaseResult.safeError()));
        }
        return new JudgeRunVO(
                result.verdict().name(),
                result.passedTestCases(),
                result.totalTestCases(),
                result.timeMs(),
                result.memoryKb(),
                result.safeError(),
                details,
                attemptId == null ? null : String.valueOf(attemptId));
    }

    @Override
    public PracticeAttemptDetailVO practiceAttempt(long attemptId, SessionPrincipal actor) {
        requireStudent(actor);
        ProblemPracticeAttempt attempt = attempts.selectById(attemptId);
        // 别人的练习记录与不存在同样 404，避免用 id 探测同学练过什么。
        if (attempt == null || !Objects.equals(attempt.getMemberId(), actor.memberId())) {
            throw ApiException.notFound();
        }
        return new PracticeAttemptDetailVO(
                String.valueOf(attempt.getId()),
                String.valueOf(attempt.getProblemId()),
                attempt.getLanguage(),
                attempt.getCode() == null ? "" : attempt.getCode(),
                attempt.getVerdict(),
                attempt.getPassedTestCases() == null ? 0 : attempt.getPassedTestCases(),
                attempt.getTotalTestCases() == null ? 0 : attempt.getTotalTestCases(),
                TimeFormat.toOffset(attempt.getCreatedAt()).toString());
    }

    /**
     * 记一条练习运行，供学习画像统计活动指标（提交数、做题数、通过率）、
     * 批改报告取失败用例快照，同时留下代码供错题本「重做」回填。
     *
     * <p>练习本身不产生提交号、不产生成绩；写失败也只记日志并返回 null，
     * 不回滚判题结果——学生已经拿到判题输出了，不该因为统计写不进去而报错，
     * 前端拿不到 attemptId 就不显示「查看批改报告」入口。
     *
     * @return 练习记录 id；写入失败返回 null
     */
    private Long recordPracticeAttempt(
            long problemId,
            long memberId,
            String language,
            String code,
            OjJudgeResult result,
            List<ProblemTestCaseVO> practiceTestCases) {
        try {
            ProblemPracticeAttempt attempt = new ProblemPracticeAttempt();
            attempt.setProblemId(problemId);
            attempt.setMemberId(memberId);
            attempt.setLanguage(language);
            attempt.setCode(code);
            attempt.setVerdict(result.verdict().name());
            attempt.setSafeError(result.safeError());
            attempt.setPassedTestCases(result.passedTestCases());
            attempt.setTotalTestCases(result.totalTestCases());
            attempt.setFailedCases(failedCasesSnapshot(result, practiceTestCases));
            attempt.setTimeMs(result.timeMs());
            attempt.setMemoryKb(result.memoryKb());
            attempt.setCreatedAt(nowUtc());
            attempts.insert(attempt);
            return attempt.getId();
        } catch (RuntimeException error) {
            LOG.warn("Failed to record practice attempt problemId={} memberId={}", problemId, memberId, error);
            return null;
        }
    }

    /**
     * 失败用例快照：最多 3 条，字段截断。
     *
     * <p>练习判题不写 oj_test_case_result，报告只能靠这份快照解释错因；
     * 输入与期望输出按测试点 position 对上，判完立刻存，不事后重跑补算。
     */
    private String failedCasesSnapshot(OjJudgeResult result, List<ProblemTestCaseVO> practiceTestCases) {
        List<SubmissionReportAi.FailedCase> cases = new ArrayList<>();
        for (var caseResult : result.testCaseResults()) {
            if (cases.size() >= SNAPSHOT_MAX_FAILED_CASES) {
                break;
            }
            if (caseResult.verdict() == OjVerdict.ACCEPTED) {
                continue;
            }
            int index = caseResult.position() - 1;
            if (index < 0 || index >= practiceTestCases.size()) {
                continue;
            }
            ProblemTestCaseVO testCase = practiceTestCases.get(index);
            cases.add(
                    new SubmissionReportAi.FailedCase(
                            caseResult.position(),
                            caseResult.verdict().name(),
                            snapshotField(testCase.input()),
                            snapshotField(caseResult.actualOutput()),
                            snapshotField(testCase.expectedOutput())));
        }
        return cases.isEmpty() ? null : Jsons.toJson(cases);
    }

    private static String snapshotField(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= SNAPSHOT_MAX_FIELD_CHARS
                ? value
                : value.substring(0, SNAPSHOT_MAX_FIELD_CHARS) + "…（已截断）";
    }

    /**
     * 正式考核做题时的试运行：随机抽 1 个正式测试点跑当前代码。
     * 不产生提交记录与成绩，且每分钟限 10 次，避免被用来逐条刷出全部测试点。
     */
    @Override
    public JudgeRunVO trialRun(long id, ProblemRunRequest request, SessionPrincipal actor) {
        requireStudent(actor);
        AssessmentProblem row = row(id);
        requirePublished(row);
        if (!allowTrial(actor)) {
            throw new ApiException(429, ErrorCode.RATE_LIMITED);
        }
        return trialResult(id, request.language(), request.code());
    }

    private JudgeRunVO trialResult(long id, String language, String code) {
        var trial = judgeWorker.trial(id, language, code);
        if (trial.testCase() == null) {
            throw bad();
        }
        var result = trial.result();
        JudgeCaseResultVO detail = new JudgeCaseResultVO(
                1,
                trial.testCase().input(),
                trial.testCase().expectedOutput(),
                result.actualOutput(),
                result.verdict().name(),
                result.timeMs(),
                result.memoryKb(),
                result.safeError());
        return new JudgeRunVO(
                result.verdict().name(),
                result.verdict() == io.github.dream07code.innovationspace.judge.OjVerdict.ACCEPTED ? 1 : 0,
                1,
                result.timeMs(),
                result.memoryKb(),
                result.safeError(),
                List.of(detail),
                null);
    }

    private boolean allowTrial(SessionPrincipal actor) {
        long key = actor.memberId() != null ? actor.memberId() : actor.userId();
        var now = clock.instant();
        var window = trialWindows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && Duration.between(window.peekFirst(), now).getSeconds() >= 60) {
                window.pollFirst();
            }
            if (window.size() >= TRIAL_PER_MINUTE) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    // ---- 权限 ----

    private void requireStudent(SessionPrincipal actor) {
        if (!"STUDENT".equals(actor.role()) || actor.memberId() == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
    }

    private static void requirePublished(AssessmentProblem row) {
        if (!"PUBLISHED".equals(row.getStatus())) {
            throw ApiException.notFound();
        }
    }

    private void requireManage(SessionPrincipal actor) {
        if (!"COLLEGE_ADMIN".equals(actor.role()) && !"DIRECTION_LEADER".equals(actor.role())) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
    }

    private void requireVisible(SessionPrincipal actor, AssessmentProblem row) {
        if (!"STUDENT".equals(actor.role())) {
            return;
        }
        if (!"PUBLISHED".equals(row.getStatus())) {
            throw ApiException.notFound();
        }
        // 别人 AI 生成的专属题不对其他学生开放：列表已过滤，这里兜住按 id 直接访问。
        // 注意包装 Long 必须用 equals 比较，>127 时 == 会因引用不同恒为 false 造成本人也 404。
        Long owner = row.getOwnerMemberId();
        if (owner != null && !Objects.equals(owner, actor.memberId())) {
            throw ApiException.notFound();
        }
    }

    // ---- 行读取 ----

    private AssessmentProblem row(long id) {
        AssessmentProblem row = problems.selectById(id);
        if (row == null) {
            throw ApiException.notFound();
        }
        return row;
    }

    private AssessmentProblem locked(long id) {
        AssessmentProblem row = problems.selectOne(Wrappers.<AssessmentProblem>lambdaQuery()
                .eq(AssessmentProblem::getId, id)
                .last("FOR UPDATE"));
        if (row == null) {
            throw ApiException.notFound();
        }
        return row;
    }

    private AssessmentProblemDetailVO detailEntity(long id) {
        return toDetail(row(id));
    }

    // ---- 视图组装 ----

    private AssessmentProblemDetailVO toDetail(AssessmentProblem row) {
        return new AssessmentProblemDetailVO(
                String.valueOf(row.getId()),
                row.getTitle(),
                row.getSummary(),
                row.getDescription(),
                row.getInputFormat(),
                row.getOutputFormat(),
                examplesFromJson(row.getExamples()),
                row.getDifficulty(),
                Jsons.toStringList(row.getTags()),
                row.getTimeLimitMs(),
                row.getMemoryLimitKb(),
                Jsons.toStringList(row.getAllowedLanguages()),
                row.getJudgeMode(),
                row.getFunctionName(),
                row.getParameterTypes() == null ? null : Jsons.toStringList(row.getParameterTypes()),
                row.getReturnType(),
                row.getStatus(),
                row.getSource() == null ? "MANUAL" : row.getSource(),
                row.getOwnerMemberId() == null ? null : String.valueOf(row.getOwnerMemberId()),
                row.getVersion(),
                TimeFormat.toOffset(row.getCreatedAt()),
                TimeFormat.toOffset(row.getUpdatedAt()));
    }

    private List<ProblemExampleVO> examplesFromJson(String json) {
        record ExampleRow(String input, String output, String explanation) {}
        List<ExampleRow> rows = Jsons.fromJson(json,
                new tools.jackson.core.type.TypeReference<List<ExampleRow>>() {});
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(r -> new ProblemExampleVO(r.input(), r.output(), r.explanation())).toList();
    }

    private List<ProblemTestCaseVO> readAssessmentTestCases(long problemId) {
        List<ProblemTestCaseVO> result = new ArrayList<>();
        for (ProblemAssessmentTestCase row : assessmentCases.selectList(Wrappers.<ProblemAssessmentTestCase>lambdaQuery()
                .eq(ProblemAssessmentTestCase::getProblemId, problemId)
                .orderByAsc(ProblemAssessmentTestCase::getPosition))) {
            result.add(new ProblemTestCaseVO(row.getPosition(), row.getInput(), row.getExpectedOutput()));
        }
        return result;
    }

    private List<ProblemTestCaseVO> readPracticeTestCases(long problemId) {
        List<ProblemTestCaseVO> result = new ArrayList<>();
        for (ProblemPracticeTestCase row : practiceCases.selectList(Wrappers.<ProblemPracticeTestCase>lambdaQuery()
                .eq(ProblemPracticeTestCase::getProblemId, problemId)
                .orderByAsc(ProblemPracticeTestCase::getPosition))) {
            result.add(new ProblemTestCaseVO(row.getPosition(), row.getInput(), row.getExpectedOutput()));
        }
        return result;
    }

    private void saveAssessmentTestCases(long problemId, List<ProblemTestCaseRequest> list) {
        if (list == null) {
            return;
        }
        LocalDateTime now = nowUtc();
        int position = 1;
        for (ProblemTestCaseRequest testCase : list) {
            ProblemAssessmentTestCase row = new ProblemAssessmentTestCase();
            row.setProblemId(problemId);
            row.setPosition(position++);
            row.setInput(testCase.input());
            row.setExpectedOutput(testCase.expectedOutput());
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            assessmentCases.insert(row);
        }
    }

    private void savePracticeTestCases(long problemId, List<ProblemTestCaseRequest> list) {
        if (list == null) {
            return;
        }
        LocalDateTime now = nowUtc();
        int position = 1;
        for (ProblemTestCaseRequest testCase : list) {
            ProblemPracticeTestCase row = new ProblemPracticeTestCase();
            row.setProblemId(problemId);
            row.setPosition(position++);
            row.setInput(testCase.input());
            row.setExpectedOutput(testCase.expectedOutput());
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            practiceCases.insert(row);
        }
    }

    private void audit(SessionPrincipal actor, String action, long id) {
        // 题库审计写 assessment_audit（资源类型 ASSESSMENT_PROBLEM），与考核审计同表。
        io.github.dream07code.innovationspace.entity.AssessmentAudit row =
                new io.github.dream07code.innovationspace.entity.AssessmentAudit();
        row.setActorUserId(actor.userId());
        row.setAction(action);
        row.setResourceType("ASSESSMENT_PROBLEM");
        row.setResourceId(id);
        row.setSummary(action);
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        assessmentAudit.insert(row);
    }

    // ---- 校验（与旧实现逐条对应；结构/必填/长度由 Bean Validation 先行） ----

    private void validateCreate(ProblemCreateRequest request) {
        languages(request.allowedLanguages());
        String mode = judgeMode(request.judgeMode());
        // 新建题目只允许函数传参模式；命令行读写仅限存量题目继续判题。
        if ("STDIO".equals(mode)) {
            throw bad();
        }
        validateTestCaseField(request.assessmentTestCases(), true);
        validateTestCaseField(request.practiceTestCases(), false);
        FunctionHarness.Signature signature = signatureFor(mode, request.functionName(), request.parameterTypes(), request.returnType());
        validateFunctionTestCases(signature, request.assessmentTestCases(), true);
        validateFunctionTestCases(signature, request.practiceTestCases(), false);
    }

    private void validateUpdate(ProblemUpdateRequest request) {
        boolean any = request.isTitleProvided() || request.isSummaryProvided() || request.isDescriptionProvided()
                || request.isInputFormatProvided() || request.isOutputFormatProvided() || request.isExamplesProvided()
                || request.isDifficultyProvided() || request.isTagsProvided() || request.isTimeLimitMsProvided()
                || request.isMemoryLimitKbProvided() || request.isAllowedLanguagesProvided()
                || request.isAssessmentTestCasesProvided() || request.isPracticeTestCasesProvided()
                || request.isJudgeModeProvided() || request.isFunctionNameProvided()
                || request.isParameterTypesProvided() || request.isReturnTypeProvided();
        if (!any) {
            throw bad();
        }
        if (request.isExamplesProvided()) {
            examples(request.getExamples());
        }
        if (request.isTagsProvided()) {
            tags(request.getTags());
        }
        if (request.isAllowedLanguagesProvided()) {
            languages(request.getAllowedLanguages());
        }
        if (request.isJudgeModeProvided()) {
            judgeMode(request.getJudgeMode());
        }
        // 命令行模式下这三个字段会显式传 null，真正的组合校验在按生效签名执行。
        if (request.isFunctionNameProvided() && request.getFunctionName() != null) {
            functionName(request.getFunctionName());
        }
        if (request.isParameterTypesProvided() && request.getParameterTypes() != null) {
            parameterTypeValues(request.getParameterTypes());
        }
        if (request.isReturnTypeProvided() && request.getReturnType() != null) {
            returnTypeValue(request.getReturnType());
        }
        if (request.isAssessmentTestCasesProvided()) {
            validateTestCaseField(request.getAssessmentTestCases(), true);
        }
        if (request.isPracticeTestCasesProvided()) {
            validateTestCaseField(request.getPracticeTestCases(), false);
        }
    }

    private static String judgeMode(String value) {
        if (value == null) {
            return "FUNCTION";
        }
        if (!"FUNCTION".equals(value) && !"STDIO".equals(value)) {
            throw bad();
        }
        return value;
    }

    private static String functionName(String value) {
        if (value == null || !value.matches("[A-Za-z_][A-Za-z0-9_]{0,63}")) {
            throw bad();
        }
        return value;
    }

    private static String returnTypeValue(String value) {
        if (value == null) {
            throw bad();
        }
        try {
            FunctionHarness.ValueType.parse(value);
            return value;
        } catch (IllegalArgumentException error) {
            throw bad();
        }
    }

    private static List<String> parameterTypeValues(List<String> values) {
        if (values == null || values.size() > 4) {
            throw bad();
        }
        var result = new ArrayList<String>();
        for (String text : values) {
            try {
                FunctionHarness.ValueType.parse(text);
            } catch (IllegalArgumentException error) {
                throw bad();
            }
            result.add(text);
        }
        return result;
    }

    private static FunctionHarness.Signature signatureFor(
            String mode, String functionName, List<String> parameterTypes, String returnType) {
        if (!"FUNCTION".equals(mode)) {
            return null;
        }
        try {
            return FunctionHarness.signature(
                    functionName(functionName),
                    parameterTypeValues(parameterTypes),
                    returnTypeValue(returnType));
        } catch (IllegalArgumentException error) {
            throw bad();
        }
    }

    private String functionNameOrNull(String mode, String value) {
        return "FUNCTION".equals(mode) ? functionName(value) : null;
    }

    private String parameterTypesJson(String mode, List<String> values) {
        return "FUNCTION".equals(mode) ? json.writeValueAsString(parameterTypeValues(values)) : null;
    }

    private String returnTypeOrNull(String mode, String value) {
        return "FUNCTION".equals(mode) ? returnTypeValue(value) : null;
    }

    private static void validateFunctionTestCases(
            FunctionHarness.Signature signature, List<ProblemTestCaseRequest> value, boolean required) {
        if (value == null) {
            if (required) {
                throw bad();
            }
            return;
        }
        for (ProblemTestCaseRequest testCase : value) {
            try {
                FunctionHarness.parseArguments(signature, testCase.input());
            } catch (IllegalArgumentException error) {
                throw bad();
            }
        }
    }

    /** 测试点集合：required 时至少一个；最多 100 个（输入/输出长度与键集已由 DTO/注解约束）。 */
    private static void validateTestCaseField(List<ProblemTestCaseRequest> value, boolean required) {
        if (value == null) {
            if (required) {
                throw bad();
            }
            return;
        }
        if ((required && value.isEmpty()) || value.size() > 100) {
            throw bad();
        }
    }

    private static List<Map<String, Object>> examples(List<ProblemExampleRequest> value) {
        if (value == null || value.size() > 20) {
            throw bad();
        }
        var result = new ArrayList<Map<String, Object>>();
        for (ProblemExampleRequest example : value) {
            if (example.input() == null || example.input().isBlank()
                    || example.output() == null || example.output().isBlank()) {
                throw bad();
            }
            var output = new LinkedHashMap<String, Object>();
            output.put("input", example.input());
            output.put("output", example.output());
            if (example.explanation() != null) {
                output.put("explanation", example.explanation());
            }
            result.add(output);
        }
        return result;
    }

    private static List<String> tags(List<String> value) {
        if (value == null || value.size() > 20) {
            throw bad();
        }
        var result = new ArrayList<String>();
        for (String tag : value) {
            if (tag == null || tag.isBlank() || tag.length() > 40) {
                throw bad();
            }
            result.add(tag);
        }
        return result;
    }

    private static List<String> languages(List<String> value) {
        if (value == null || value.isEmpty() || value.size() > 6) {
            throw bad();
        }
        var result = new ArrayList<String>();
        for (String language : value) {
            if (!LANGUAGES.contains(language)) {
                throw bad();
            }
            result.add(language);
        }
        return result;
    }

    private static long requireVersion(Long value) {
        if (value == null || value < 1) {
            throw bad();
        }
        return value;
    }

    /** 导入信封里的单道题目与建题请求同构，直接按同一条校验路径走。 */
    private ProblemCreateRequest toCreateRequest(Map<String, Object> problem) {
        return json.convertValue(problem, ProblemCreateRequest.class);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    /** 建题入库：字段已由 validateCreate 校验过，这里只做插入与回填。 */
    private long insertProblem(ProblemCreateRequest request, SessionPrincipal actor) {
        AssessmentProblem row = new AssessmentProblem();
        row.setTitle(request.title());
        row.setSummary(request.summary());
        row.setDescription(request.description());
        row.setInputFormat(request.inputFormat());
        row.setOutputFormat(request.outputFormat());
        row.setExamples(Jsons.toJson(examples(request.examples())));
        row.setDifficulty(request.difficulty());
        row.setTags(Jsons.toJson(tags(request.tags())));
        row.setTimeLimitMs(request.timeLimitMs());
        row.setMemoryLimitKb(request.memoryLimitKb());
        row.setAllowedLanguages(Jsons.toJson(languages(request.allowedLanguages())));
        row.setJudgeMode(judgeMode(request.judgeMode()));
        row.setFunctionName(functionNameOrNull(judgeMode(request.judgeMode()), request.functionName()));
        row.setParameterTypes(parameterTypesJson(judgeMode(request.judgeMode()), request.parameterTypes()));
        row.setReturnType(returnTypeOrNull(judgeMode(request.judgeMode()), request.returnType()));
        row.setStatus("DRAFT");
        row.setVersion(1L);
        row.setCreatedBy(actor.userId());
        row.setCreatedAt(nowUtc());
        row.setUpdatedAt(nowUtc());
        problems.insert(row);
        return row.getId();
    }

    /** 批量导入校验：请求体大小、条数上限、逐条合法性、标题去重。 */
    private List<ProblemImportErrorVO> validateImportRequest(Map<String, Object> request, String requestJson) {
        var errors = new ArrayList<ProblemImportErrorVO>();
        if (requestJson.getBytes(StandardCharsets.UTF_8).length > IMPORT_MAX_BYTES) {
            errors.add(new ProblemImportErrorVO(0, "REQUEST_TOO_LARGE"));
            return errors;
        }
        if (request == null || request.size() != 1 || !request.containsKey("problems")) {
            errors.add(new ProblemImportErrorVO(0, "INVALID_IMPORT"));
            return errors;
        }
        if (!(request.get("problems") instanceof List<?> problemList)) {
            errors.add(new ProblemImportErrorVO(0, "INVALID_IMPORT"));
            return errors;
        }
        if (problemList.isEmpty()) {
            errors.add(new ProblemImportErrorVO(0, "INVALID_IMPORT"));
            return errors;
        }
        if (problemList.size() > 100) {
            errors.add(new ProblemImportErrorVO(0, "TOO_MANY_PROBLEMS"));
            return errors;
        }
        var titles = new HashSet<String>();
        for (int index = 0; index < problemList.size(); index++) {
            try {
                validateImportProblem(problemList.get(index));
                String title = String.valueOf(((Map<?, ?>) problemList.get(index)).get("title"))
                        .trim()
                        .toLowerCase(Locale.ROOT);
                if (!titles.add(title)) {
                    errors.add(new ProblemImportErrorVO(index, "DUPLICATE_TITLE"));
                }
            } catch (ApiException exception) {
                errors.add(new ProblemImportErrorVO(index, "INVALID_PROBLEM"));
            }
            if (errors.size() >= 100) {
                break;
            }
        }
        return errors;
    }

    private void validateImportProblem(Object value) {
        if (!(value instanceof Map<?, ?> raw)) {
            throw bad();
        }
        Set<String> allowed = Set.of(
                "title", "summary", "description", "inputFormat", "outputFormat", "examples", "difficulty",
                "tags", "timeLimitMs", "memoryLimitKb", "allowedLanguages", "judgeMode", "functionName",
                "parameterTypes", "returnType", "assessmentTestCases", "practiceTestCases");
        if (!allowed.containsAll(raw.keySet())) {
            throw bad();
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> item = (Map<String, Object>) raw;
        ProblemCreateRequest request = json.convertValue(item, ProblemCreateRequest.class);
        validateCreate(request);
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }
}
