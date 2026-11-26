package io.github.dream07code.innovationspace.service.impl;



import io.github.dream07code.innovationspace.service.support.AssessmentStatePolicy;
import io.github.dream07code.innovationspace.enums.AssessmentStatus;
import io.github.dream07code.innovationspace.service.support.QuizReviewPolicy;
import io.github.dream07code.innovationspace.service.AssessmentService;


import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AssessmentServiceImpl implements AssessmentService {
  /** PATCH /assessments/{id} 允许携带的字段；契约 additionalProperties=false，多一个字段就 400。 */
  private static final Set<String> UPDATE_FIELDS =
      Set.of("title", "description", "startAt", "endAt", "allowedLanguages", "items", "pointsEnabled");

  private final JdbcTemplate jdbc;
  private final IdempotencyService idem;
  private final Clock clock;
  private final TransactionTemplate tx;
  private final AssessmentStatePolicy states = new AssessmentStatePolicy();
  private final io.github.dream07code.innovationspace.service.AnswerSheetService answerSheets;
  private final io.github.dream07code.innovationspace.service.AssessmentPointsRewardService pointsRewards;
  private final io.github.dream07code.innovationspace.service.QuizReviewService reviews;
  private final JsonMapper json = JsonMapper.builder().build();

  public AssessmentServiceImpl(
      JdbcTemplate jdbc,
      IdempotencyService idem,
      Clock clock,
      PlatformTransactionManager manager,
      io.github.dream07code.innovationspace.service.AnswerSheetService answerSheets,
      io.github.dream07code.innovationspace.service.AssessmentPointsRewardService pointsRewards,
      io.github.dream07code.innovationspace.service.QuizReviewService reviews) {
    this.jdbc = jdbc;
    this.idem = idem;
    this.clock = clock;
    this.tx = new TransactionTemplate(manager);
    this.answerSheets = answerSheets;
    this.pointsRewards = pointsRewards;
    this.reviews = reviews;
  }

  public IdempotencyService.StoredResponse create(
      Map<String, Object> request, SessionPrincipal actor, String key) {
    long directionId = validateCreate(request);
    requireManageDirection(actor, directionId);
    return idem.executeLegacy(
        actor,
        "POST",
        "/api/v1/assessments",
        key,
        json.writeValueAsString(request),
        () ->
            tx.execute(
                status -> {
                  Instant now = clock.instant();
                  jdbc.update(
                      "INSERT INTO assessment(title,description,direction_id,status,points_enabled,start_at,end_at,allowed_languages,version,created_by,created_at,updated_at)"
                          + " VALUES(?,?,?,'DRAFT',?,?,?,?,'1',?,?,?)",
                      requiredText(request, "title", 120),
                      requiredText(request, "description", 10000),
                      directionId,
                      booleanField(request),
                      offset(request.get("startAt")),
                      offset(request.get("endAt")),
                      json.writeValueAsString(languages(request.get("allowedLanguages"))),
                      actor.userId(),
                      Timestamp.from(now),
                      Timestamp.from(now));
                  long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                  saveItems(id, parseItems(request.get("items")));
                  audit(actor, "ASSESSMENT_CREATED", id, "Created assessment");
                  return new IdempotencyService.StoredResponse(
                      201, json.writeValueAsString(ApiResponse.success(response(id))));
                }));
  }

  public Map<String, Object> get(long id, SessionPrincipal actor) {
    var row = row(id);
    requireVisible(actor, row);
    return response(id);
  }

  public Map<String, Object> list(
      SessionPrincipal actor, int page, int size, String status, String directionValue) {
    if (page < 1 || size < 1 || size > 200) throw bad();
    if (status != null && !Set.of("DRAFT", "PUBLISHED", "CLOSED", "ARCHIVED").contains(status)) throw bad();
    Long directionId = directionValue == null ? null : parseId(directionValue);
    var args = new ArrayList<Object>();
    var where = new StringBuilder(" WHERE 1=1");
    if ("COLLEGE_ADMIN".equals(actor.role())) {
      // no scope restriction
    } else if ("DIRECTION_LEADER".equals(actor.role())) {
      if (actor.managedDirectionIds().isEmpty()) where.append(" AND 1=0");
      else {
        where.append(" AND direction_id IN (")
            .append(String.join(",", java.util.Collections.nCopies(actor.managedDirectionIds().size(), "?")))
            .append(")");
        args.addAll(actor.managedDirectionIds());
      }
    } else {
      // 学生看本方向两类考核：
      //   1) 正在进行（PUBLISHED）的，需要参加；
      //   2) 本人参加过的历史考核（有程序题提交或答题卡），发布成绩后要能回来看分数。
      // 只放行 PUBLISHED 会让发布后的考核从列表消失（发布前置是 CLOSED）；
      // 而只按状态放行 CLOSED/ARCHIVED 又会把没参加的考核塞给学生，
      // 结果页只能显示「0 分」，容易被理解成本人考了 0 分。
      where.append(
          " AND direction_id=? AND (status='PUBLISHED'"
              + " OR EXISTS(SELECT 1 FROM assessment_submission s"
              + " WHERE s.assessment_id=assessment.id AND s.member_id=?)"
              + " OR EXISTS(SELECT 1 FROM assessment_answer_sheet sh"
              + " WHERE sh.assessment_id=assessment.id AND sh.member_id=?))");
      args.add(memberDirection(actor.memberId()));
      args.add(actor.memberId());
      args.add(actor.memberId());
    }
    if (directionId != null) {
      where.append(" AND direction_id=?");
      args.add(directionId);
    }
    if (status != null) {
      where.append(" AND status=?");
      args.add(status);
    }
    String from = " FROM assessment" + where;
    List<Long> ids =
        jdbc.queryForList(
            "SELECT id" + from + " ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",
            Long.class,
            append(args, size, (page - 1) * size));
    List<Map<String, Object>> items = new ArrayList<>();
    for (Long id : ids) items.add(response(id));
    Long total = jdbc.queryForObject("SELECT COUNT(*)" + from, Long.class, args.toArray());
    return Map.of("items", items, "page", page, "size", size, "total", total);
  }

  public Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor) {
    if (request == null || request.size() < 2 || !request.containsKey("version"))
      throw bad("version plus at least one updatable field is required");
    long version = version(request.get("version"));
    return tx.execute(
        status -> {
          var before = locked(id);
          requireManageDirection(actor, ((Number) before.get("direction_id")).longValue());
          if (!"DRAFT".equals(before.get("status"))) throw new ApiException(409, ErrorCode.INVALID_STATE);
          if (version != ((Number) before.get("version")).longValue())
            throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
          Map<String, Object> values = new LinkedHashMap<>(request);
          values.remove("version");
          var unsupported = new java.util.LinkedHashSet<>(values.keySet());
          unsupported.removeAll(UPDATE_FIELDS);
          if (!unsupported.isEmpty()) throw bad("unsupported fields " + unsupported);
          var fields = new ArrayList<String>();
          var args = new ArrayList<Object>();
          if (values.containsKey("title")) { fields.add("title=?"); args.add(requiredText(values, "title", 120)); }
          if (values.containsKey("description")) { fields.add("description=?"); args.add(requiredText(values, "description", 10000)); }
          if (values.containsKey("startAt")) { fields.add("start_at=?"); args.add(offset(values.get("startAt"))); }
          if (values.containsKey("endAt")) { fields.add("end_at=?"); args.add(offset(values.get("endAt"))); }
          if (values.containsKey("allowedLanguages")) { fields.add("allowed_languages=?"); args.add(json.writeValueAsString(languages(values.get("allowedLanguages")))); }
          if (values.containsKey("pointsEnabled")) { fields.add("points_enabled=?"); args.add(booleanField(values)); }
          if (fields.isEmpty() && !values.containsKey("items"))
            throw bad("at least one updatable field is required");
          fields.add("version=version+1");
          fields.add("updated_at=?");
          args.add(Timestamp.from(clock.instant()));
          args.add(id);
          jdbc.update("UPDATE assessment SET " + String.join(",", fields) + " WHERE id=?", args.toArray());
          if (values.containsKey("items")) {
            var parsedItems = parseItems(values.get("items"));
            jdbc.update("DELETE FROM assessment_item WHERE assessment_id=?", id);
            saveItems(id, parsedItems);
          }
          audit(actor, "ASSESSMENT_UPDATED", id, "Updated assessment");
          return response(id);
        });
  }

  public IdempotencyService.StoredResponse command(
      long id, Map<String, Object> request, SessionPrincipal actor, String key, String action) {
    if (request == null || request.size() != 1 || !request.containsKey("version")) throw bad();
    long version = version(request.get("version"));
    AssessmentStatus target =
        "publish".equals(action) ? AssessmentStatus.PUBLISHED : AssessmentStatus.CLOSED;
    String path = "/api/v1/assessments/" + id + "/" + action;
    return idem.executeLegacy(
        actor,
        "POST",
        path,
        key,
        json.writeValueAsString(request),
        () ->
            tx.execute(
                status -> {
                  var before = locked(id);
                  requireManageDirection(actor, ((Number) before.get("direction_id")).longValue());
                  AssessmentStatus current = AssessmentStatus.valueOf((String) before.get("status"));
                  if (!states.canTransition(current, target))
                    throw new ApiException(409, ErrorCode.INVALID_STATE);
                  if (version != ((Number) before.get("version")).longValue())
                    throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                  jdbc.update(
                      "UPDATE assessment SET status=?,version=version+1,updated_at=? WHERE id=?",
                      target.name(),
                      Timestamp.from(clock.instant()),
                      id);
                  if (target == AssessmentStatus.CLOSED) {
                    // 提前关闭等同提前截止：在批草稿自动交卷判分，不留在批学生被清零。
                    answerSheets.submitAllDrafts(id);
                    // 积分改到“发布成绩”时结算，避免按自动分先发一次。
                  }
                  if (target == AssessmentStatus.PUBLISHED) {
                    var publishedProblemIds =
                        jdbc.queryForList(
                            "SELECT p.id FROM assessment_problem p JOIN assessment_item i"
                                + " ON i.problem_id=p.id WHERE i.assessment_id=? AND p.status='DRAFT'"
                                + " ORDER BY i.position",
                            Long.class,
                            id);
                    jdbc.update(
                        "UPDATE assessment_problem p JOIN assessment_item i"
                            + " ON i.problem_id=p.id SET p.status='PUBLISHED',p.version=p.version+1,"
                            + " p.updated_at=? WHERE i.assessment_id=? AND p.status='DRAFT'",
                        Timestamp.from(clock.instant()),
                        id);
                    for (Long problemId : publishedProblemIds)
                      auditProblem(actor, "ASSESSMENT_PROBLEM_PUBLISHED", problemId);
                    // 客观题同口径：发布即锁定，杜绝交卷后改答案翻盘。
                    jdbc.update(
                        "UPDATE quiz_question q JOIN assessment_item i"
                            + " ON i.question_id=q.id SET q.status='PUBLISHED',q.updated_at=?"
                            + " WHERE i.assessment_id=? AND q.status='DRAFT'",
                        Timestamp.from(clock.instant()),
                        id);
                  }
                  audit(actor, "ASSESSMENT_" + target.name(), id, "Changed assessment state");
                  return new IdempotencyService.StoredResponse(
                      200, json.writeValueAsString(ApiResponse.success(response(id))));
                }));
  }

  @Override
  public int closeExpiredAssessments() {
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc.update(
        "UPDATE assessment SET status='CLOSED',version=version+1,updated_at=?"
            + " WHERE status='PUBLISHED' AND end_at<?",
        now,
        now);
  }

  @Override
  public IdempotencyService.StoredResponse publishResults(
      long id, Map<String, Object> request, SessionPrincipal actor, String key) {
    if (request == null || request.size() != 1 || !request.containsKey("version")) throw bad();
    long version = version(request.get("version"));
    return idem.executeLegacy(
        actor,
        "POST",
        "/api/v1/assessments/" + id + "/publish-results",
        key,
        json.writeValueAsString(request),
        () ->
            tx.execute(
                status -> {
                  var before = locked(id);
                  requireManageDirection(actor, ((Number) before.get("direction_id")).longValue());
                  if (version != ((Number) before.get("version")).longValue())
                    throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                  boolean published = before.get("results_published_at") != null;
                  int pending = reviews.pendingCount(id);
                  if (!QuizReviewPolicy.canPublish(
                      (String) before.get("status"), published, pending))
                    throw new ApiException(409, ErrorCode.INVALID_STATE);
                  Timestamp now = Timestamp.from(clock.instant());
                  jdbc.update(
                      "UPDATE assessment SET results_published_at=?,results_published_by=?,"
                          + " version=version+1,updated_at=? WHERE id=?",
                      now,
                      actor.userId(),
                      now,
                      id);
                  boolean settled = Boolean.TRUE.equals(before.get("points_enabled"));
                  if (settled) pointsRewards.settle(id);
                  audit(actor, "ASSESSMENT_RESULTS_PUBLISHED", id, "Published assessment results");
                  var out = new LinkedHashMap<String, Object>();
                  out.put("publishedAt", time(now));
                  out.put("publisher", String.valueOf(actor.userId()));
                  out.put("settled", settled);
                  return new IdempotencyService.StoredResponse(
                      200, json.writeValueAsString(ApiResponse.success(out)));
                }));
  }

  /** 可选布尔字段：缺省 false；传入时必须是真的布尔。 */
  private static boolean booleanField(Map<String, Object> request) {
    Object value = request.get("pointsEnabled");
    if (value == null) return false;
    if (!(value instanceof Boolean b)) throw bad("pointsEnabled must be a boolean");
    return b;
  }

  private long validateCreate(Map<String, Object> request) {
    if (request == null) throw bad();
    requiredText(request, "title", 120);
    requiredText(request, "description", 10000);
    long directionId = parseId(requiredText(request, "directionId", 19));
    var start = offset(request.get("startAt"));
    var end = offset(request.get("endAt"));
    if (!end.isAfter(start)) throw bad();
    languages(request.get("allowedLanguages"));
    parseItems(request.get("items"));
    return directionId;
  }

  /** 混合条目：type+refId 去重，引用必须存在且未停用，分值 1–100。 */
  private record ParsedItem(String type, long refId, int score) {}

  private List<ParsedItem> parseItems(Object value) {
    if (!(value instanceof List<?> list) || list.isEmpty())
      throw bad("items must be a non-empty array");
    var seen = new java.util.HashSet<String>();
    var out = new ArrayList<ParsedItem>();
    for (int index = 0; index < list.size(); index++) {
      if (!(list.get(index) instanceof Map<?, ?> item))
        throw bad("items[" + index + "] must be an object");
      String type = String.valueOf(item.get("type"));
      if (!Set.of("PROGRAM", "QUIZ").contains(type))
        throw bad("items[" + index + "].type must be PROGRAM or QUIZ");
      Object refIdValue = item.get("refId");
      if (!(refIdValue instanceof String refIdText))
        throw bad("items[" + index + "].refId must be a decimal string");
      long refId;
      try {
        refId = Long.parseLong(refIdText);
      } catch (NumberFormatException error) {
        throw bad("items[" + index + "].refId must be a decimal string");
      }
      Object scoreValue = item.get("score");
      if (!(scoreValue instanceof Number scoreNumber)
          || scoreNumber.intValue() != scoreNumber.doubleValue()
          || scoreNumber.intValue() < 1
          || scoreNumber.intValue() > 100)
        throw bad("items[" + index + "].score must be an integer in 1..100");
      if (!seen.add(type + ":" + refId))
        throw bad("items[" + index + "] repeats an earlier entry; one item may only be added once");
      out.add(new ParsedItem(type, refId, scoreNumber.intValue()));
    }
    return out;
  }

  private void saveItems(long assessmentId, List<ParsedItem> items) {
    int position = 1;
    for (ParsedItem item : items) {
      String table = "PROGRAM".equals(item.type()) ? "assessment_problem" : "quiz_question";
      Integer exists =
          jdbc.queryForObject(
              "SELECT COUNT(*) FROM " + table + " WHERE id=? AND status<>'RETIRED'",
              Integer.class,
              item.refId());
      if (exists == null || exists == 0)
        throw bad(
            "items["
                + (position - 1)
                + "] refers to a missing or retired "
                + item.type()
                + " question");
      jdbc.update(
          "INSERT INTO assessment_item(assessment_id,position,item_type,problem_id,question_id,score)"
              + " VALUES(?,?,?,?,?,?)",
          assessmentId,
          position,
          item.type(),
          "PROGRAM".equals(item.type()) ? item.refId() : null,
          "QUIZ".equals(item.type()) ? item.refId() : null,
          item.score());
      position++;
    }
  }

  private void requireManageDirection(SessionPrincipal actor, long directionId) {
    if ("COLLEGE_ADMIN".equals(actor.role())) return;
    if ("DIRECTION_LEADER".equals(actor.role()) && actor.managedDirectionIds().contains(directionId)) return;
    throw new ApiException(403, ErrorCode.FORBIDDEN);
  }

  private void requireVisible(SessionPrincipal actor, Map<String, Object> row) {
    long directionId = ((Number) row.get("direction_id")).longValue();
    if ("COLLEGE_ADMIN".equals(actor.role())) return;
    if ("DIRECTION_LEADER".equals(actor.role()) && actor.managedDirectionIds().contains(directionId)) return;
    if ("STUDENT".equals(actor.role())
        && Set.of("PUBLISHED", "CLOSED", "ARCHIVED").contains(row.get("status"))
        && directionId == memberDirection(actor.memberId())) return;
    throw new ApiException(404, ErrorCode.NOT_FOUND);
  }

  private long memberDirection(Long memberId) {
    if (memberId == null) throw new ApiException(403, ErrorCode.FORBIDDEN);
    return jdbc.queryForObject("SELECT direction_id FROM member WHERE id=?", Long.class, memberId);
  }

  private Map<String, Object> row(long id) {
    var rows = jdbc.queryForList("SELECT * FROM assessment WHERE id=?", id);
    if (rows.isEmpty()) throw new ApiException(404, ErrorCode.NOT_FOUND);
    return rows.getFirst();
  }

  private Map<String, Object> locked(long id) {
    var rows = jdbc.queryForList("SELECT * FROM assessment WHERE id=? FOR UPDATE", id);
    if (rows.isEmpty()) throw new ApiException(404, ErrorCode.NOT_FOUND);
    return rows.getFirst();
  }

  private Map<String, Object> response(long id) {
    var row = row(id);
    var out = new LinkedHashMap<String, Object>();
    out.put("id", String.valueOf(row.get("id")));
    out.put("title", row.get("title"));
    out.put("description", row.get("description"));
    out.put("directionId", String.valueOf(row.get("direction_id")));
    out.put("directionName", jdbc.queryForObject("SELECT name FROM direction WHERE id=?", String.class, row.get("direction_id")));
    out.put("status", row.get("status"));
    out.put("pointsEnabled", Boolean.TRUE.equals(row.get("points_enabled")));
    out.put("resultsPublished", row.get("results_published_at") != null);
    out.put("resultsPublishedAt", time(row.get("results_published_at")));
    out.put("startAt", time(row.get("start_at")));
    out.put("endAt", time(row.get("end_at")));
    out.put("allowedLanguages", json.readValue(String.valueOf(row.get("allowed_languages")), List.class));
    var itemRows =
        jdbc.queryForList(
            "SELECT position,item_type,COALESCE(problem_id,question_id) AS ref_id,score"
                + " FROM assessment_item WHERE assessment_id=? ORDER BY position",
            id);
    var items = new ArrayList<Map<String, Object>>();
    var problemIds = new ArrayList<String>();
    for (var itemRow : itemRows) {
      var item = new LinkedHashMap<String, Object>();
      item.put("position", ((Number) itemRow.get("position")).intValue());
      item.put("type", itemRow.get("item_type"));
      item.put("refId", String.valueOf(itemRow.get("ref_id")));
      item.put("score", ((Number) itemRow.get("score")).intValue());
      items.add(item);
      if ("PROGRAM".equals(itemRow.get("item_type")))
        problemIds.add(String.valueOf(itemRow.get("ref_id")));
    }
    out.put("items", items);
    // problemIds 为兼容旧学生视图保留的派生字段（仅程序题条目）。
    out.put("problemIds", problemIds);
    out.put("version", row.get("version"));
    out.put("createdAt", time(row.get("created_at")));
    out.put("updatedAt", time(row.get("updated_at")));
    return out;
  }

  private void audit(SessionPrincipal actor, String action, long id, String summary) {
    jdbc.update(
        "INSERT INTO assessment_audit(actor_user_id,action,resource_type,resource_id,summary,result,occurred_at)"
            + " VALUES(?,?, 'ASSESSMENT',?,?, 'SUCCESS',?)",
        actor.userId(),
        action,
        id,
        summary,
        Timestamp.from(clock.instant()));
  }

  private void auditProblem(SessionPrincipal actor, String action, long id) {
    jdbc.update(
        "INSERT INTO assessment_audit(actor_user_id,action,resource_type,resource_id,summary,result,occurred_at)"
            + " VALUES(?,?, 'ASSESSMENT_PROBLEM',?,?, 'SUCCESS',?)",
        actor.userId(),
        action,
        id,
        "Published linked problem",
        Timestamp.from(clock.instant()));
  }

  private static Object[] append(List<Object> args, Object... extra) {
    Object[] result = new Object[args.size() + extra.length];
    for (int i = 0; i < args.size(); i++) result[i] = args.get(i);
    for (int i = 0; i < extra.length; i++) result[args.size() + i] = extra[i];
    return result;
  }

  private static String requiredText(Map<String, Object> request, String field, int max) {
    Object value = request.get(field);
    if (!(value instanceof String text) || text.isBlank() || text.length() > max) throw bad();
    return text;
  }

  private static long parseId(String value) {
    if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw bad();
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException error) {
      throw bad();
    }
  }

  private static long version(Object value) {
    if (!(value instanceof Number number) || number.longValue() < 1)
      throw bad("version must be a positive integer");
    return number.longValue();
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

  private static OffsetDateTime offset(Object value) {
    if (!(value instanceof String text)) throw bad();
    try {
      return OffsetDateTime.parse(text);
    } catch (RuntimeException error) {
      throw bad();
    }
  }

  private static String time(Object value) {
    if (value == null) return null;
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

  /** 便于排查的 400：细节只进日志（见 GlobalExceptionHandler），响应文案仍是通用文案。 */
  private static ApiException bad(String detail) {
    return new ApiException(400, ErrorCode.INVALID_REQUEST, detail);
  }
}
