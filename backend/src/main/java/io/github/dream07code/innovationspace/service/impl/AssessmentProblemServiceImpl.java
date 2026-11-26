package io.github.dream07code.innovationspace.service.impl;





import io.github.dream07code.innovationspace.service.support.AssessmentStatePolicy;
import io.github.dream07code.innovationspace.judge.FunctionHarness;
import io.github.dream07code.innovationspace.judge.OjVerdict;
import io.github.dream07code.innovationspace.enums.ProblemStatus;
import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.judge.AssessmentJudgeWorker;


import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.validation.RequestFields;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AssessmentProblemServiceImpl implements AssessmentProblemService {
  private static final Logger LOG = LoggerFactory.getLogger(AssessmentProblemServiceImpl.class);
  private final JdbcTemplate jdbc;
  private final IdempotencyService idem;
  private final Clock clock;
  private final TransactionTemplate tx;
  private final AssessmentStatePolicy states = new AssessmentStatePolicy();
  private static final int IMPORT_MAX_BYTES = 5 * 1024 * 1024;
  private static final Set<String> LANGUAGES = Set.of("java", "python", "cpp", "javascript", "go", "rust");
  private final AssessmentJudgeWorker judgeWorker;
  private final JsonMapper json = JsonMapper.builder().build();
  /** 每个成员最近一分钟的试运行时间戳，防止借试运行穷举正式测试点。 */
  private final Map<Long, ArrayDeque<Instant>> trialWindows = new ConcurrentHashMap<>();
  private static final int TRIAL_PER_MINUTE = 10;

  public AssessmentProblemServiceImpl(
      JdbcTemplate jdbc,
      IdempotencyService idem,
      Clock clock,
      PlatformTransactionManager manager,
      AssessmentJudgeWorker judgeWorker) {
    this.jdbc = jdbc;
    this.idem = idem;
    this.clock = clock;
    this.tx = new TransactionTemplate(manager);
    this.judgeWorker = judgeWorker;
  }

  public IdempotencyService.StoredResponse create(
      Map<String, Object> request, SessionPrincipal actor, String key) {
    requireManage(actor);
    validate(request);
    validateTestCaseField(request.get("assessmentTestCases"), true);
    validateTestCaseField(request.get("practiceTestCases"), false);
    return idem.executeLegacy(
        actor,
        "POST",
        "/api/v1/assessment-problems",
        key,
        json.writeValueAsString(request),
        () ->
            tx.execute(
                status -> {
                  long id = insertProblem(request, actor);
                  saveTestCases(
                      id,
                      "assessment_problem_assessment_test_case",
                      request.get("assessmentTestCases"));
                  saveTestCases(
                      id,
                      "assessment_problem_practice_test_case",
                      request.get("practiceTestCases"));
                  audit(actor, "ASSESSMENT_PROBLEM_CREATED", id);
                  return new IdempotencyService.StoredResponse(
                      201, json.writeValueAsString(ApiResponse.success(response(id))));
                }));
  }

  public IdempotencyService.StoredResponse importProblems(
      Map<String, Object> request, SessionPrincipal actor, String key) {
    requireManage(actor);
    String requestJson = json.writeValueAsString(request);
    return idem.executeLegacy(
        actor,
        "POST",
        "/api/v1/assessment-problems/import",
        key,
        requestJson,
        () -> {
          var errors = validateImportRequest(request, requestJson);
          if (!errors.isEmpty()) return importFailure(errors);
          @SuppressWarnings("unchecked")
          var problems = (List<Object>) request.get("problems");
          return tx.execute(
              status -> {
                var ids = new ArrayList<String>();
                for (Object item : problems) {
                  @SuppressWarnings("unchecked")
                  var problem = (Map<String, Object>) item;
                  long id = insertProblem(problem, actor);
                  saveTestCases(
                      id,
                      "assessment_problem_assessment_test_case",
                      problem.get("assessmentTestCases"));
                  saveTestCases(
                      id,
                      "assessment_problem_practice_test_case",
                      problem.get("practiceTestCases"));
                  audit(actor, "ASSESSMENT_PROBLEM_IMPORTED", id);
                  ids.add(String.valueOf(id));
                }
                return new IdempotencyService.StoredResponse(
                    201,
                    json.writeValueAsString(
                        ApiResponse.success(importResult(ids, List.of()))));
              });
        });
  }

  public Map<String, Object> get(long id, SessionPrincipal actor) {
    var row = row(id);
    requireVisible(actor, row);
    return response(id);
  }

  public Map<String, Object> testCases(long id, SessionPrincipal actor) {
    requireManage(actor);
    row(id);
    return Map.of(
        "assessmentTestCases",
        readTestCases(id, "assessment_problem_assessment_test_case"),
        "practiceTestCases",
        readTestCases(id, "assessment_problem_practice_test_case"));
  }

  public Map<String, Object> practiceTestCases(long id, SessionPrincipal actor) {
    requireStudent(actor);
    var row = row(id);
    // 练习入口同样只对本人可见：别拿 id 直接刷别人的 AI 专属题。
    requireVisible(actor, row);
    return Map.of("practiceTestCases", readTestCases(id, "assessment_problem_practice_test_case"));
  }

  public Map<String, Object> practiceRun(
      long id, Map<String, Object> request, SessionPrincipal actor) {
    requireStudent(actor);
    var row = row(id);
    requireVisible(actor, row);
    if (request == null) throw bad();
    // 只接受 language/code：多带字段直接拒绝，并指出是哪个字段。
    RequestFields.rejectUnknown(request, Set.of("language", "code"));
    RequestFields.requirePresent(request, "language", "code");
    if (!(request.get("language") instanceof String language) || !LANGUAGES.contains(language))
      throw bad();
    if (!(request.get("code") instanceof String code) || code.isBlank() || code.length() > 200000)
      throw bad();
    var practiceCases = readTestCases(id, "assessment_problem_practice_test_case");
    if (practiceCases.isEmpty()) {
      // 本题没有单独配置练习测试点：退回随机 1 个正式测试点，避免成员看到空结果。
      if (!allowTrial(actor)) throw new ApiException(429, ErrorCode.RATE_LIMITED);
      return trialResult(id, language, code);
    }
    var result = judgeWorker.practice(id, language, code);
    recordPracticeAttempt(id, actor.memberId(), language, code, result);
    var cases = practiceCases;
    var details = new ArrayList<Map<String, Object>>();
    for (var testCaseResult : result.testCaseResults()) {
      int index = testCaseResult.position() - 1;
      if (index < 0 || index >= cases.size()) continue;
      var testCase = cases.get(index);
      var detail = new LinkedHashMap<String, Object>();
      detail.put("position", testCaseResult.position());
      detail.put("input", testCase.get("input"));
      detail.put("expectedOutput", testCase.get("expectedOutput"));
      detail.put("actualOutput", testCaseResult.actualOutput());
      detail.put("verdict", testCaseResult.verdict().name());
      detail.put("timeMs", testCaseResult.timeMs());
      detail.put("memoryKb", testCaseResult.memoryKb());
      detail.put("safeError", testCaseResult.safeError());
      details.add(detail);
    }
    var out = new LinkedHashMap<String, Object>();
    out.put("verdict", result.verdict().name());
    out.put("passedTestCases", result.passedTestCases());
    out.put("totalTestCases", result.totalTestCases());
    out.put("timeMs", result.timeMs());
    out.put("memoryKb", result.memoryKb());
    out.put("safeError", result.safeError());
    out.put("testCaseResults", details);
    return out;
  }

  /**
   * 记一条练习运行，供学习画像统计活动指标（提交数、做题数、通过率），
   * 同时留下代码供错题本「重做」回填。
   *
   * <p>练习本身不产生提交号、不产生成绩；写失败也只记日志，
   * 不回滚判题结果——学生已经拿到判题输出了，不该因为统计写不进去而报错。
   */
  private void recordPracticeAttempt(
      long problemId,
      long memberId,
      String language,
      String code,
      OjJudgeResult result) {
    try {
      jdbc.update(
          "INSERT INTO problem_practice_attempt(problem_id,member_id,language,code,verdict,"
              + " passed_test_cases,total_test_cases,created_at) VALUES(?,?,?,?,?,?,?,?)",
          problemId,
          memberId,
          language,
          code,
          result.verdict().name(),
          result.passedTestCases(),
          result.totalTestCases(),
          Timestamp.from(clock.instant()));
    } catch (RuntimeException error) {
      LOG.warn("Failed to record practice attempt problemId={} memberId={}", problemId, memberId, error);
    }
  }

  /**
   * 正式考核做题时的试运行：随机抽 1 个正式测试点跑当前代码。
   * 不产生提交记录与成绩，且每分钟限 10 次，避免被用来逐条刷出全部测试点。
   */
  public Map<String, Object> trialRun(
      long id, Map<String, Object> request, SessionPrincipal actor) {
    requireStudent(actor);
    var row = row(id);
    requirePublished(row);
    if (request == null) throw bad();
    // 只接受 language/code：多带字段直接拒绝，并指出是哪个字段。
    RequestFields.rejectUnknown(request, Set.of("language", "code"));
    RequestFields.requirePresent(request, "language", "code");
    if (!(request.get("language") instanceof String language) || !LANGUAGES.contains(language))
      throw bad();
    if (!(request.get("code") instanceof String code) || code.isBlank() || code.length() > 200000)
      throw bad();
    if (!allowTrial(actor)) throw new ApiException(429, ErrorCode.RATE_LIMITED);
    return trialResult(id, language, code);
  }

  private Map<String, Object> trialResult(long id, String language, String code) {
    var trial = judgeWorker.trial(id, language, code);
    if (trial.testCase() == null) throw bad();
    var result = trial.result();
    var detail = new LinkedHashMap<String, Object>();
    detail.put("position", 1);
    detail.put("input", trial.testCase().input());
    detail.put("expectedOutput", trial.testCase().expectedOutput());
    detail.put("actualOutput", result.actualOutput());
    detail.put("verdict", result.verdict().name());
    detail.put("timeMs", result.timeMs());
    detail.put("memoryKb", result.memoryKb());
    detail.put("safeError", result.safeError());
    var out = new LinkedHashMap<String, Object>();
    out.put("verdict", result.verdict().name());
    out.put("passedTestCases", result.verdict() == OjVerdict.ACCEPTED ? 1 : 0);
    out.put("totalTestCases", 1);
    out.put("timeMs", result.timeMs());
    out.put("memoryKb", result.memoryKb());
    out.put("safeError", result.safeError());
    out.put("testCaseResults", List.of(detail));
    return out;
  }

  private boolean allowTrial(SessionPrincipal actor) {
    long key = actor.memberId() != null ? actor.memberId() : actor.userId();
    var now = clock.instant();
    var window = trialWindows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
    synchronized (window) {
      while (!window.isEmpty()
          && Duration.between(window.peekFirst(), now).getSeconds() >= 60) window.pollFirst();
      if (window.size() >= TRIAL_PER_MINUTE) return false;
      window.addLast(now);
      return true;
    }
  }

  public Map<String, Object> list(
      SessionPrincipal actor,
      int page,
      int size,
      boolean mine,
      String keyword,
      String status,
      String difficulty,
      String ids) {
    if (page < 1 || size < 1 || size > 200) throw bad();
    if (mine && actor.memberId() == null)
      throw new ApiException(400, ErrorCode.INVALID_REQUEST, "mine requires a member");

    // 过滤条件全部下推到 SQL：前端分页后，搜索与筛选必须作用于全库，
    // 否则只能在当前 20 条里搜，翻页就丢结果。
    var conditions = new ArrayList<String>();
    var args = new ArrayList<Object>();
    var idFilter = parseIds(ids);
    if (!idFilter.isEmpty()) {
      // 考核详情等调用方按挂题 id 精准取题目；题库列表是 id DESC 分页，
      // 靠「第一页 ∩ 挂题」过滤会在题目总数超过一页时丢掉老题。
      conditions.add("id IN (" + String.join(",", java.util.Collections.nCopies(idFilter.size(), "?")) + ")");
      args.addAll(idFilter);
    }
    if ("STUDENT".equals(actor.role())) {
      // 学生看公共题 + 本人 AI 生成的专属题；带 mine=true 时收窄到只有自己生成的。
      conditions.add("status='PUBLISHED'");
      if (mine) {
        conditions.add("owner_member_id=?");
      } else {
        conditions.add("(owner_member_id IS NULL OR owner_member_id=?)");
      }
      args.add(actor.memberId());
    } else {
      requireManage(actor);
      if (status != null && !status.isBlank()) {
        conditions.add("status=?");
        args.add(status);
      }
    }
    if (difficulty != null && !difficulty.isBlank()) {
      conditions.add("difficulty=?");
      args.add(difficulty);
    }

    var terms = keyword == null || keyword.isBlank() ? List.<String>of() : List.of(keyword.trim());
    var pageResult = queryProblems(conditions, args, terms, page, size);
    // 题型名与题库标题不一致时（如学生搜「计数质数」而题目叫「统计质数个数」），
    // 整词搜不到就退回二元组模糊匹配，保证搜全库而不是只搜到同名词。
    if (pageResult.total() == 0 && terms.size() == 1 && terms.getFirst().length() >= 3) {
      pageResult = queryProblems(conditions, args, bigrams(terms.getFirst()), page, size);
    }

    var items = new ArrayList<Map<String, Object>>();
    for (Long id : pageResult.ids()) items.add(response(id));
    return Map.of("items", items, "page", page, "size", size, "total", pageResult.total());
  }

  /** 解析逗号分隔的题目 id（十进制、去重、最多 100 个）；空串返回空列表，格式非法直接 400。 */
  private static List<Long> parseIds(String raw) {
    if (raw == null || raw.isBlank()) return List.of();
    var out = new java.util.LinkedHashSet<Long>();
    for (String part : raw.split(",")) {
      String token = part.trim();
      if (token.isEmpty() || !token.matches("\\d{1,9}")) throw bad();
      out.add(Long.parseLong(token));
      if (out.size() > 100) throw bad();
    }
    return List.copyOf(out);
  }

  private record ProblemPage(List<Long> ids, long total) {}

  /** 按条件分页查题目 id 与总数；terms 非空时每个词匹配标题、摘要、标签与题面，词之间取并集。 */
  private ProblemPage queryProblems(
      List<String> conditions,
      List<Object> baseArgs,
      List<String> terms,
      int page,
      int size) {
    // 条件可能一条都没有（管理员不加状态筛选时就是这样），不能直接拼 " WHERE " 加空串，
    // 否则 SQL 变成 "... WHERE  ORDER BY ..." 直接语法错误，前端只看到 0 条。
    var predicates = new ArrayList<>(conditions);
    var args = new ArrayList<Object>(baseArgs);
    if (!terms.isEmpty()) {
      var groups = new ArrayList<String>();
      for (String term : terms) {
        groups.add("(title LIKE ? OR summary LIKE ? OR tags LIKE ? OR description LIKE ?)");
        var pattern = "%" + term + "%";
        args.add(pattern);
        args.add(pattern);
        args.add(pattern);
        args.add(pattern);
      }
      predicates.add("(" + String.join(" OR ", groups) + ")");
    }
    var where = new StringBuilder();
    if (!predicates.isEmpty()) {
      where.append(" WHERE ").append(String.join(" AND ", predicates));
    }
    var ids =
        jdbc.queryForList(
            "SELECT id FROM assessment_problem" + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
            Long.class,
            appendArgs(args.toArray(), size, (page - 1) * size));
    Long total =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM assessment_problem" + where, Long.class, args.toArray());
    return new ProblemPage(ids, total == null ? 0 : total);
  }

  /** 「计数质数」这类多字词拆成二元组，任一命中即可。 */
  private static List<String> bigrams(String keyword) {
    var grams = new LinkedHashSet<String>();
    for (int i = 0; i + 2 <= keyword.length(); i++) grams.add(keyword.substring(i, i + 2));
    return List.copyOf(grams);
  }

  public Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor) {
    validateUpdate(request);
    if (request.containsKey("assessmentTestCases"))
      validateTestCaseField(request.get("assessmentTestCases"), true);
    if (request.containsKey("practiceTestCases"))
      validateTestCaseField(request.get("practiceTestCases"), false);
    requireManage(actor);
    long version = version(request.get("version"));
    return tx.execute(
        status -> {
          var before = locked(id);
          if (!"DRAFT".equals(before.get("status"))) throw new ApiException(409, ErrorCode.INVALID_STATE);
          if (version != ((Number) before.get("version")).longValue())
            throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
          Map<String, Object> values = new LinkedHashMap<>(request);
          values.remove("version");
          if (values.isEmpty()) throw bad();
          String effectiveMode =
              values.containsKey("judgeMode")
                  ? judgeMode(values.get("judgeMode"))
                  : String.valueOf(before.get("judge_mode"));
          // 禁止把题目切换成命令行读写；存量 STDIO 题显式保持原模式视为未变更。
          if ("STDIO".equals(effectiveMode)
              && !"STDIO".equals(String.valueOf(before.get("judge_mode")))) throw bad();
          if ("FUNCTION".equals(effectiveMode)) {
            var effective = new LinkedHashMap<String, Object>();
            effective.put("functionName", values.getOrDefault("functionName", before.get("function_name")));
            effective.put(
                "parameterTypes",
                values.containsKey("parameterTypes")
                    ? values.get("parameterTypes")
                    : jsonList(before.get("parameter_types")));
            effective.put("returnType", values.getOrDefault("returnType", before.get("return_type")));
            var signature = signatureFor(effectiveMode, effective);
            if (values.containsKey("assessmentTestCases"))
              validateFunctionTestCases(signature, values.get("assessmentTestCases"), true);
            else if (values.containsKey("judgeMode"))
              throw bad(); // 切换为函数模式时必须同时提交测试点
            if (values.containsKey("practiceTestCases"))
              validateFunctionTestCases(signature, values.get("practiceTestCases"), false);
          }
          var fields = new ArrayList<String>();
          var args = new ArrayList<Object>();
          if (values.containsKey("title")) { fields.add("title=?"); args.add(text(values, "title", 120)); }
          if (values.containsKey("summary")) { fields.add("summary=?"); args.add(text(values, "summary", 300)); }
          if (values.containsKey("description")) { fields.add("description=?"); args.add(text(values, "description", 20000)); }
          if (values.containsKey("inputFormat")) { fields.add("input_format=?"); args.add(text(values, "inputFormat", 5000)); }
          if (values.containsKey("outputFormat")) { fields.add("output_format=?"); args.add(text(values, "outputFormat", 5000)); }
          if (values.containsKey("examples")) { fields.add("examples=?"); args.add(json.writeValueAsString(examples(values.get("examples")))); }
          if (values.containsKey("difficulty")) { fields.add("difficulty=?"); args.add(difficulty(values.get("difficulty"))); }
          if (values.containsKey("tags")) { fields.add("tags=?"); args.add(json.writeValueAsString(tags(values.get("tags")))); }
          if (values.containsKey("timeLimitMs")) { fields.add("time_limit_ms=?"); args.add(integer(values.get("timeLimitMs"), 100, 30000)); }
          if (values.containsKey("memoryLimitKb")) { fields.add("memory_limit_kb=?"); args.add(integer(values.get("memoryLimitKb"), 1024, 1048576)); }
          if (values.containsKey("allowedLanguages")) { fields.add("allowed_languages=?"); args.add(json.writeValueAsString(languages(values.get("allowedLanguages")))); }
          if (values.containsKey("judgeMode")) {
            String mode = judgeMode(values.get("judgeMode"));
            fields.add("judge_mode=?");
            args.add(mode);
            fields.add("function_name=?");
            args.add(functionNameOrNull(mode, values.get("functionName")));
            fields.add("parameter_types=?");
            args.add(parameterTypesJson(mode, values.get("parameterTypes")));
            fields.add("return_type=?");
            args.add(returnTypeOrNull(mode, values.get("returnType")));
          } else {
            if (values.containsKey("functionName")) { fields.add("function_name=?"); args.add(functionName(values.get("functionName"))); }
            if (values.containsKey("parameterTypes")) { fields.add("parameter_types=?"); args.add(json.writeValueAsString(parameterTypeValues(values.get("parameterTypes")))); }
            if (values.containsKey("returnType")) { fields.add("return_type=?"); args.add(returnTypeValue(values.get("returnType"))); }
          }
          fields.add("version=version+1");
          fields.add("updated_at=?");
          args.add(Timestamp.from(clock.instant()));
          args.add(id);
          jdbc.update("UPDATE assessment_problem SET " + String.join(",", fields) + " WHERE id=?", args.toArray());
          if (values.containsKey("assessmentTestCases")) {
            jdbc.update("DELETE FROM assessment_problem_assessment_test_case WHERE problem_id=?", id);
            saveTestCases(id, "assessment_problem_assessment_test_case", values.get("assessmentTestCases"));
          }
          if (values.containsKey("practiceTestCases")) {
            jdbc.update("DELETE FROM assessment_problem_practice_test_case WHERE problem_id=?", id);
            saveTestCases(id, "assessment_problem_practice_test_case", values.get("practiceTestCases"));
          }
          audit(actor, "ASSESSMENT_PROBLEM_UPDATED", id);
          return response(id);
        });
  }

  public IdempotencyService.StoredResponse retire(
      long id, Map<String, Object> request, SessionPrincipal actor, String key) {
    if (request == null || request.size() != 1 || !request.containsKey("version")) throw bad();
    long version = version(request.get("version"));
    return idem.executeLegacy(
        actor,
        "POST",
        "/api/v1/assessment-problems/" + id + "/retire",
        key,
        json.writeValueAsString(request),
        () ->
            tx.execute(
                status -> {
                  var before = locked(id);
                  requireManage(actor);
                  ProblemStatus current = ProblemStatus.valueOf((String) before.get("status"));
                  if (!states.canTransition(current, ProblemStatus.RETIRED))
                    throw new ApiException(409, ErrorCode.INVALID_STATE);
                  if (version != ((Number) before.get("version")).longValue())
                    throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                  jdbc.update(
                      "UPDATE assessment_problem SET status='RETIRED',version=version+1,updated_at=? WHERE id=?",
                      Timestamp.from(clock.instant()),
                      id);
                  audit(actor, "ASSESSMENT_PROBLEM_RETIRED", id);
                  return new IdempotencyService.StoredResponse(
                      200, json.writeValueAsString(ApiResponse.success(response(id))));
                }));
  }

  /**
   * 物理删除未被引用的题目。被考核条目引用或已有提交记录的题目返回 409 PROBLEM_IN_USE，
   * 只能退役；测试点两表随外键级联清理。
   */
  public IdempotencyService.StoredResponse delete(
      long id, Map<String, Object> request, SessionPrincipal actor, String key) {
    if (request == null || request.size() != 1 || !request.containsKey("version")) throw bad();
    long version = version(request.get("version"));
    return idem.executeLegacy(
        actor,
        "POST",
        "/api/v1/assessment-problems/" + id + "/delete",
        key,
        json.writeValueAsString(request),
        () ->
            tx.execute(
                status -> {
                  var before = locked(id);
                  requireManage(actor);
                  if (version != ((Number) before.get("version")).longValue())
                    throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                  if (referenced(id)) throw new ApiException(409, ErrorCode.PROBLEM_IN_USE);
                  jdbc.update("DELETE FROM assessment_problem WHERE id=?", id);
                  audit(actor, "ASSESSMENT_PROBLEM_DELETED", id);
                  return new IdempotencyService.StoredResponse(
                      200, json.writeValueAsString(ApiResponse.success(null)));
                }));
  }

  private boolean referenced(long id) {
    Long items =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM assessment_item WHERE problem_id=?", Long.class, id);
    Long submissions =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM assessment_submission WHERE problem_id=?", Long.class, id);
    return (items != null && items > 0) || (submissions != null && submissions > 0);
  }

  private void requireStudent(SessionPrincipal actor) {
    if (!"STUDENT".equals(actor.role()) || actor.memberId() == null)
      throw new ApiException(403, ErrorCode.FORBIDDEN);
  }

  private static void requirePublished(Map<String, Object> row) {
    if (!"PUBLISHED".equals(row.get("status"))) throw new ApiException(404, ErrorCode.NOT_FOUND);
  }

  private void requireManage(SessionPrincipal actor) {
    if (!"COLLEGE_ADMIN".equals(actor.role()) && !"DIRECTION_LEADER".equals(actor.role()))
      throw new ApiException(403, ErrorCode.FORBIDDEN);
  }

  private void requireVisible(SessionPrincipal actor, Map<String, Object> row) {
    if (!"STUDENT".equals(actor.role())) return;
    if (!"PUBLISHED".equals(row.get("status")))
      throw new ApiException(404, ErrorCode.NOT_FOUND);
    // 别人 AI 生成的专属题不对其他学生开放：列表已过滤，这里兜住按 id 直接访问。
    Object owner = row.get("owner_member_id");
    if (owner != null && !String.valueOf(owner).equals(String.valueOf(actor.memberId())))
      throw new ApiException(404, ErrorCode.NOT_FOUND);
  }

  private Map<String, Object> row(long id) {
    var rows = jdbc.queryForList("SELECT * FROM assessment_problem WHERE id=?", id);
    if (rows.isEmpty()) throw new ApiException(404, ErrorCode.NOT_FOUND);
    return rows.getFirst();
  }

  private Map<String, Object> locked(long id) {
    var rows = jdbc.queryForList("SELECT * FROM assessment_problem WHERE id=? FOR UPDATE", id);
    if (rows.isEmpty()) throw new ApiException(404, ErrorCode.NOT_FOUND);
    return rows.getFirst();
  }

  private Map<String, Object> response(long id) {
    var row = row(id);
    var out = new LinkedHashMap<String, Object>();
    out.put("id", String.valueOf(row.get("id")));
    out.put("title", row.get("title"));
    out.put("summary", row.get("summary"));
    out.put("description", row.get("description"));
    out.put("inputFormat", row.get("input_format"));
    out.put("outputFormat", row.get("output_format"));
    out.put("examples", json.readValue(String.valueOf(row.get("examples")), List.class));
    out.put("difficulty", row.get("difficulty"));
    out.put("tags", json.readValue(String.valueOf(row.get("tags")), List.class));
    out.put("timeLimitMs", row.get("time_limit_ms"));
    out.put("memoryLimitKb", row.get("memory_limit_kb"));
    out.put("allowedLanguages", json.readValue(String.valueOf(row.get("allowed_languages")), List.class));
    out.put("judgeMode", row.get("judge_mode"));
    out.put("functionName", row.get("function_name"));
    out.put("parameterTypes",
        row.get("parameter_types") == null
            ? null
            : json.readValue(String.valueOf(row.get("parameter_types")), List.class));
    out.put("returnType", row.get("return_type"));
    out.put("status", row.get("status"));
    out.put("source", row.get("source") == null ? "MANUAL" : row.get("source"));
    out.put("ownerMemberId",
        row.get("owner_member_id") == null ? null : String.valueOf(row.get("owner_member_id")));
    out.put("version", row.get("version"));
    out.put("createdAt", time(row.get("created_at")));
    out.put("updatedAt", time(row.get("updated_at")));
    return out;
  }

  /** JDBC 可变参数：把固定前缀参数与分页参数拼成一个数组。 */
  private static Object[] appendArgs(Object[] base, Object... extra) {
    var result = java.util.Arrays.copyOf(base, base.length + extra.length);
    System.arraycopy(extra, 0, result, base.length, extra.length);
    return result;
  }

  private void audit(SessionPrincipal actor, String action, long id) {
    jdbc.update(
        "INSERT INTO assessment_audit(actor_user_id,action,resource_type,resource_id,summary,result,occurred_at) VALUES(?,?, 'ASSESSMENT_PROBLEM',?,?, 'SUCCESS',?)",
        actor.userId(),
        action,
        id,
        action,
        Timestamp.from(clock.instant()));
  }

  private static void validate(Map<String, Object> request) {
    if (request == null) throw bad();
    text(request, "title", 120);
    text(request, "summary", 300);
    text(request, "description", 20000);
    text(request, "inputFormat", 5000);
    text(request, "outputFormat", 5000);
    examples(request.get("examples"));
    difficulty(request.get("difficulty"));
    tags(request.get("tags"));
    integer(request.get("timeLimitMs"), 100, 30000);
    integer(request.get("memoryLimitKb"), 1024, 1048576);
    languages(request.get("allowedLanguages"));
    String mode = judgeMode(request.get("judgeMode"));
    // 新建题目只允许函数传参模式；命令行读写仅限存量题目继续判题。
    if ("STDIO".equals(mode)) throw bad();
    var signature = signatureFor(mode, request);
    if ("FUNCTION".equals(mode)) {
      validateFunctionTestCases(signature, request.get("assessmentTestCases"), true);
      validateFunctionTestCases(signature, request.get("practiceTestCases"), false);
    }
  }

  private static String judgeMode(Object value) {
    if (value == null) return "FUNCTION";
    if (!(value instanceof String text) || !Set.of("STDIO", "FUNCTION").contains(text)) throw bad();
    return text;
  }

  private static String functionName(Object value) {
    if (!(value instanceof String text) || !text.matches("[A-Za-z_][A-Za-z0-9_]{0,63}")) throw bad();
    return text;
  }

  private static String returnTypeValue(Object value) {
    if (!(value instanceof String text)) throw bad();
    try {
      FunctionHarness.ValueType.parse(text);
      return text;
    } catch (IllegalArgumentException error) {
      throw bad();
    }
  }

  @SuppressWarnings("unchecked")
  private static List<String> parameterTypeValues(Object value) {
    if (!(value instanceof List<?> list) || list.size() > 4) throw bad();
    var result = new ArrayList<String>();
    for (Object item : list) {
      if (!(item instanceof String text)) throw bad();
      try {
        FunctionHarness.ValueType.parse(text);
      } catch (IllegalArgumentException error) {
        throw bad();
      }
      result.add(text);
    }
    return result;
  }

  private static FunctionHarness.Signature signatureFor(String mode, Map<String, Object> source) {
    if (!"FUNCTION".equals(mode)) return null;
    try {
      return FunctionHarness.signature(
          functionName(source.get("functionName")),
          parameterTypeValues(source.get("parameterTypes")),
          returnTypeValue(source.get("returnType")));
    } catch (IllegalArgumentException error) {
      throw bad();
    }
  }

  private List<?> jsonList(Object value) {
    if (value == null) return List.of();
    if (value instanceof List<?> list) return list;
    try {
      return json.readValue(String.valueOf(value), List.class);
    } catch (RuntimeException error) {
      return List.of();
    }
  }

  private String functionNameOrNull(String mode, Object value) {
    return "FUNCTION".equals(mode) ? functionName(value) : null;
  }

  private String parameterTypesJson(String mode, Object value) {
    return "FUNCTION".equals(mode) ? json.writeValueAsString(parameterTypeValues(value)) : null;
  }

  private String returnTypeOrNull(String mode, Object value) {
    return "FUNCTION".equals(mode) ? returnTypeValue(value) : null;
  }

  private static void validateFunctionTestCases(
      FunctionHarness.Signature signature, Object value, boolean required) {
    if (value == null) {
      if (required) throw bad();
      return;
    }
    if (!(value instanceof List<?> list)) throw bad();
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> testCase) || !(testCase.get("input") instanceof String input))
        throw bad();
      try {
        FunctionHarness.parseArguments(signature, input);
      } catch (IllegalArgumentException error) {
        throw bad();
      }
    }
  }

  private static void validateTestCaseField(Object value, boolean required) {
    if (value == null) {
      if (required) throw bad();
      return;
    }
    if (!(value instanceof List<?> list) || (required && list.isEmpty()) || list.size() > 100) throw bad();
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> testCase)) throw bad();
      if (!Set.of("input", "expectedOutput").containsAll(testCase.keySet())
          || testCase.keySet().size() != 2) throw bad();
      if (!(testCase.get("input") instanceof String input)
          || input.length() > 1_000_000) throw bad();
      if (!(testCase.get("expectedOutput") instanceof String expected)
          || expected.length() > 1_000_000) throw bad();
    }
  }

  private static void validateUpdate(Map<String, Object> request) {
    if (request == null || request.size() < 2 || !request.containsKey("version")) throw bad();
    var allowed = Set.of("version", "title", "summary", "description", "inputFormat", "outputFormat", "examples", "difficulty", "tags", "timeLimitMs", "memoryLimitKb", "allowedLanguages", "assessmentTestCases", "practiceTestCases", "judgeMode", "functionName", "parameterTypes", "returnType");
    if (!allowed.containsAll(request.keySet())) throw bad();
    for (var entry : request.entrySet()) {
      String key = entry.getKey();
      if (key.equals("version")) continue;
      Object value = entry.getValue();
      switch (key) {
        case "title" -> text(Map.of(key, value), key, 120);
        case "summary" -> text(Map.of(key, value), key, 300);
        case "description" -> text(Map.of(key, value), key, 20000);
        case "inputFormat" -> text(Map.of(key, value), key, 5000);
        case "outputFormat" -> text(Map.of(key, value), key, 5000);
        case "examples" -> examples(value);
        case "difficulty" -> difficulty(value);
        case "tags" -> tags(value);
        case "timeLimitMs" -> integer(value, 100, 30000);
        case "memoryLimitKb" -> integer(value, 1024, 1048576);
        case "allowedLanguages" -> languages(value);
        case "judgeMode" -> judgeMode(value);
        // 命令行模式下这三个字段会显式传 null，真正的组合校验在下方按生效签名执行。
        case "functionName" -> { if (value != null) functionName(value); }
        case "parameterTypes" -> { if (value != null) parameterTypeValues(value); }
        case "returnType" -> { if (value != null) returnTypeValue(value); }
        case "assessmentTestCases" -> validateTestCaseField(value, true);
        case "practiceTestCases" -> validateTestCaseField(value, false);
        default -> throw bad();
      }
    }
  }

  private static String text(Map<String, Object> request, String field, int max) {
    Object value = request.get(field);
    if (!(value instanceof String text) || text.isBlank() || text.length() > max) throw bad();
    return text;
  }

  private static int integer(Object value, int min, int max) {
    if (!(value instanceof Number number) || number.intValue() != number.longValue()
        || number.intValue() < min || number.intValue() > max) throw bad();
    return number.intValue();
  }

  private static String difficulty(Object value) {
    if (!(value instanceof String text) || !Set.of("EASY", "MEDIUM", "HARD").contains(text)) throw bad();
    return text;
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> examples(Object value) {
    if (!(value instanceof List<?> list) || list.size() > 20) throw bad();
    var result = new ArrayList<Map<String, Object>>();
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> example)) throw bad();
      var output = new LinkedHashMap<String, Object>();
      if (!(example.get("input") instanceof String input) || input.isBlank()) throw bad();
      if (!(example.get("output") instanceof String out) || out.isBlank()) throw bad();
      output.put("input", input);
      output.put("output", out);
      if (example.get("explanation") != null) {
        if (!(example.get("explanation") instanceof String explanation)) throw bad();
        output.put("explanation", explanation);
      }
      if (!Set.of("input", "output", "explanation").containsAll(example.keySet())) throw bad();
      result.add(output);
    }
    return result;
  }

  @SuppressWarnings("unchecked")
  private static List<String> tags(Object value) {
    if (!(value instanceof List<?> list) || list.size() > 20) throw bad();
    var result = new ArrayList<String>();
    for (Object item : list) {
      if (!(item instanceof String tag) || tag.isBlank() || tag.length() > 40) throw bad();
      result.add(tag);
    }
    return result;
  }

  @SuppressWarnings("unchecked")
  private static List<String> languages(Object value) {
    if (!(value instanceof List<?> list) || list.isEmpty() || list.size() > 6) throw bad();
    var result = new ArrayList<String>();
    for (Object item : list) {
      if (!(item instanceof String language)
          || !Set.of("java", "python", "cpp", "javascript", "go", "rust").contains(language)) throw bad();
      result.add(language);
    }
    return result;
  }

  private long insertProblem(Map<String, Object> request, SessionPrincipal actor) {
    Instant now = clock.instant();
    jdbc.update(
        "INSERT INTO assessment_problem(title,summary,description,input_format,output_format,examples,difficulty,tags,time_limit_ms,memory_limit_kb,allowed_languages,judge_mode,function_name,parameter_types,return_type,status,version,created_by,created_at,updated_at)"
            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, 'DRAFT',1,?,?,?)",
        text(request, "title", 120),
        text(request, "summary", 300),
        text(request, "description", 20000),
        text(request, "inputFormat", 5000),
        text(request, "outputFormat", 5000),
        json.writeValueAsString(examples(request.get("examples"))),
        request.get("difficulty"),
        json.writeValueAsString(tags(request.get("tags"))),
        integer(request.get("timeLimitMs"), 100, 30000),
        integer(request.get("memoryLimitKb"), 1024, 1048576),
        json.writeValueAsString(languages(request.get("allowedLanguages"))),
        judgeMode(request.get("judgeMode")),
        functionNameOrNull(judgeMode(request.get("judgeMode")), request.get("functionName")),
        parameterTypesJson(judgeMode(request.get("judgeMode")), request.get("parameterTypes")),
        returnTypeOrNull(judgeMode(request.get("judgeMode")), request.get("returnType")),
        actor.userId(),
        Timestamp.from(now),
        Timestamp.from(now));
    return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
  }

  private List<Map<String, Object>> validateImportRequest(
      Map<String, Object> request, String requestJson) {
    var errors = new ArrayList<Map<String, Object>>();
    if (requestJson.getBytes(StandardCharsets.UTF_8).length > IMPORT_MAX_BYTES) {
      errors.add(importError(0, "REQUEST_TOO_LARGE"));
      return errors;
    }
    if (request == null || request.size() != 1 || !request.containsKey("problems")) {
      errors.add(importError(0, "INVALID_IMPORT"));
      return errors;
    }
    if (!(request.get("problems") instanceof List<?> problems)) {
      errors.add(importError(0, "INVALID_IMPORT"));
      return errors;
    }
    if (problems.isEmpty()) {
      errors.add(importError(0, "INVALID_IMPORT"));
      return errors;
    }
    if (problems.size() > 100) {
      errors.add(importError(0, "TOO_MANY_PROBLEMS"));
      return errors;
    }
    var titles = new java.util.HashSet<String>();
    for (int index = 0; index < problems.size(); index++) {
      try {
        validateImportProblem(problems.get(index));
        String title = String.valueOf(((Map<?, ?>) problems.get(index)).get("title"))
            .trim()
            .toLowerCase(Locale.ROOT);
        if (!titles.add(title)) {
          errors.add(importError(index, "DUPLICATE_TITLE"));
        }
      } catch (ApiException exception) {
        errors.add(importError(index, "INVALID_PROBLEM"));
      }
      if (errors.size() >= 100) break;
    }
    return errors;
  }

  private static void validateImportProblem(Object value) {
    if (!(value instanceof Map<?, ?> raw)) throw bad();
    var allowed =
        Set.of(
            "title",
            "summary",
            "description",
            "inputFormat",
            "outputFormat",
            "examples",
            "difficulty",
            "tags",
            "timeLimitMs",
            "memoryLimitKb",
            "allowedLanguages",
            "judgeMode",
            "functionName",
            "parameterTypes",
            "returnType",
            "assessmentTestCases",
            "practiceTestCases");
    if (!allowed.containsAll(raw.keySet())) throw bad();
    @SuppressWarnings("unchecked")
    var item = (Map<String, Object>) raw;
    validate(item);
    validateTestCaseField(item.get("assessmentTestCases"), true);
    validateTestCaseField(item.get("practiceTestCases"), false);
  }

  private static Map<String, Object> importError(int index, String code) {
    var error = new LinkedHashMap<String, Object>();
    error.put("index", index);
    error.put("code", code);
    return error;
  }

  private IdempotencyService.StoredResponse importFailure(List<Map<String, Object>> errors) {
    var body =
        Map.of(
            "code",
            "INVALID_REQUEST",
            "message",
            "Import validation failed",
            "data",
            importResult(List.of(), errors));
    return new IdempotencyService.StoredResponse(
        400, json.writeValueAsString(body));
  }

  private static Map<String, Object> importResult(
      List<String> problemIds, List<Map<String, Object>> errors) {
    var result = new LinkedHashMap<String, Object>();
    result.put("importedCount", problemIds.size());
    result.put("problemIds", problemIds);
    result.put("errors", errors);
    return result;
  }

  private void saveTestCases(long problemId, String table, Object value) {
    if (value == null) return;
    var list = (List<?>) value;
    Instant now = clock.instant();
    int position = 1;
    for (Object item : list) {
      var testCase = (Map<?, ?>) item;
      jdbc.update(
          "INSERT INTO "
              + table
              + "(problem_id,position,input,expected_output,created_at,updated_at) VALUES(?,?,?,?,?,?)",
          problemId,
          position++,
          testCase.get("input"),
          testCase.get("expectedOutput"),
          Timestamp.from(now),
          Timestamp.from(now));
    }
  }

  private List<Map<String, Object>> readTestCases(long problemId, String table) {
    var rows =
        jdbc.queryForList(
            "SELECT position,input,expected_output FROM " + table
                + " WHERE problem_id=? ORDER BY position",
            problemId);
    var result = new ArrayList<Map<String, Object>>();
    for (var row : rows) {
      result.add(
          Map.of(
              "position",
              row.get("position"),
              "input",
              row.get("input"),
              "expectedOutput",
              row.get("expected_output")));
    }
    return result;
  }

  private static long version(Object value) {
    if (!(value instanceof Number number) || number.longValue() < 1) throw bad();
    return number.longValue();
  }

  private static String time(Object value) {
    Instant instant =
        value instanceof Timestamp timestamp
            ? timestamp.toInstant()
            : value instanceof LocalDateTime local
                ? local.toInstant(ZoneOffset.UTC)
                : (Instant) value;
    return instant.atZone(ZoneId.of("Asia/Shanghai")).toOffsetDateTime().toString();
  }

  private static ApiException bad() {
    return new ApiException(400, ErrorCode.INVALID_REQUEST);
  }
}
