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
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.entity.QuizQuestion;
import io.github.dream07code.innovationspace.enums.AssessmentStatus;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentItemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentProblemMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.QuizQuestionMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AnswerSheetService;
import io.github.dream07code.innovationspace.service.AssessmentPointsRewardService;
import io.github.dream07code.innovationspace.service.AssessmentService;
import io.github.dream07code.innovationspace.service.QuizReviewService;
import io.github.dream07code.innovationspace.service.support.AssessmentStatePolicy;
import io.github.dream07code.innovationspace.service.support.QuizReviewPolicy;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 考核管理实现。
 *
 * <p>列表一次整行查出（考核 + 方向名），条目批量取回后按考核分组，替代旧实现逐条回查的 N+1；
 * 状态机（DRAFT→PUBLISHED→CLOSED→ARCHIVED）与联动（关闭补交答卷、发布挂题、发布成绩结算积分）
 * 口径与旧实现逐字一致。
 */
@Service
public class AssessmentServiceImpl implements AssessmentService {

    /** PATCH /assessments/{id} 允许携带的字段；契约 additionalProperties=false，多一个字段就 400。 */
    private static final Set<String> UPDATE_FIELDS =
            Set.of("title", "description", "startAt", "endAt", "allowedLanguages", "items", "pointsEnabled");
    private static final Set<String> STATUSES = Set.of("DRAFT", "PUBLISHED", "CLOSED", "ARCHIVED");

    private final AssessmentMapper assessments;
    private final AssessmentItemMapper items;
    private final AssessmentProblemMapper problems;
    private final QuizQuestionMapper questions;
    private final MemberMapper members;
    private final AssessmentAuditMapper audits;
    private final IdempotencyService idem;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final AssessmentStatePolicy states = new AssessmentStatePolicy();
    private final AnswerSheetService answerSheets;
    private final AssessmentPointsRewardService pointsRewards;
    private final QuizReviewService reviews;
    private final JsonMapper json = JsonMapper.builder().build();

    public AssessmentServiceImpl(
            AssessmentMapper assessments,
            AssessmentItemMapper items,
            AssessmentProblemMapper problems,
            QuizQuestionMapper questions,
            MemberMapper members,
            AssessmentAuditMapper audits,
            IdempotencyService idem,
            Clock clock,
            PlatformTransactionManager manager,
            AnswerSheetService answerSheets,
            AssessmentPointsRewardService pointsRewards,
            QuizReviewService reviews) {
        this.assessments = assessments;
        this.items = items;
        this.problems = problems;
        this.questions = questions;
        this.members = members;
        this.audits = audits;
        this.idem = idem;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
        this.answerSheets = answerSheets;
        this.pointsRewards = pointsRewards;
        this.reviews = reviews;
    }

    @Override
    public IdempotentResponse<Map<String, Object>> create(
            Map<String, Object> request, SessionPrincipal actor, String key) {
        long directionId = validateCreate(request);
        requireManageDirection(actor, directionId);
        return idem.execute(
                actor,
                "POST",
                "/api/v1/assessments",
                key,
                request,
                () -> {
                    var assessment = new Assessment();
                    assessment.setTitle(requiredText(request, "title", 120));
                    assessment.setDescription(requiredText(request, "description", 10000));
                    assessment.setDirectionId(directionId);
                    assessment.setStatus("DRAFT");
                    assessment.setPointsEnabled(booleanField(request));
                    assessment.setStartAt(toUtc(request.get("startAt")));
                    assessment.setEndAt(toUtc(request.get("endAt")));
                    assessment.setAllowedLanguages(json.writeValueAsString(languages(request.get("allowedLanguages"))));
                    assessment.setVersion(1L);
                    assessment.setCreatedBy(actor.userId());
                    LocalDateTime now = nowUtc();
                    assessment.setCreatedAt(now);
                    assessment.setUpdatedAt(now);
                    assessments.insert(assessment); // MP 回填 AUTO 主键
                    long id = assessment.getId();
                    saveItems(id, parseItems(request.get("items")));
                    audit(actor.userId(), "ASSESSMENT_CREATED", id, "Created assessment");
                    return IdempotentResponse.of(
                            201,
                            ApiResponse.success(responseOf(detailRow(id), itemRows(id))));
                });
    }

    @Override
    public Map<String, Object> get(long id, SessionPrincipal actor) {
        var row = detailRow(id);
        requireVisible(actor, row);
        return responseOf(row, itemRows(id));
    }

    @Override
    public PageResult<Map<String, Object>> list(
            SessionPrincipal actor, int page, int size, String status, String directionValue) {
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        if (status != null && !STATUSES.contains(status)) {
            throw bad();
        }
        Long directionId = directionValue == null ? null : parseId(directionValue);
        String role = actor.role();
        var result =
                assessments.selectAssessmentPage(
                        Page.of(page, size),
                        role,
                        "STUDENT".equals(role) ? memberDirection(actor.memberId()) : null,
                        "STUDENT".equals(role) ? actor.memberId() : null,
                        "DIRECTION_LEADER".equals(role) ? actor.managedDirectionIds() : null,
                        directionId,
                        status);
        var ids = new ArrayList<Long>();
        for (var row : result.getRecords()) {
            ids.add(row.id());
        }
        var itemsByAssessment = itemRowsByIds(ids);
        var responseItems = new ArrayList<Map<String, Object>>();
        for (var row : result.getRecords()) {
            responseItems.add(responseOf(row, itemsByAssessment.getOrDefault(row.id(), List.of())));
        }
        return PageResult.of(responseItems, page, size, result.getTotal());
    }

    @Override
    public Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor) {
        if (request == null || request.size() < 2 || !request.containsKey("version")) {
            throw bad("version plus at least one updatable field is required");
        }
        long version = version(request.get("version"));
        return tx.execute(
                status -> {
                    var before = locked(id);
                    requireManageDirection(actor, before.getDirectionId());
                    if (!"DRAFT".equals(before.getStatus())) {
                        throw new ApiException(409, ErrorCode.INVALID_STATE);
                    }
                    if (version != before.getVersion()) {
                        throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                    }
                    Map<String, Object> values = new LinkedHashMap<>(request);
                    values.remove("version");
                    var unsupported = new LinkedHashSet<>(values.keySet());
                    unsupported.removeAll(UPDATE_FIELDS);
                    if (!unsupported.isEmpty()) {
                        throw bad("unsupported fields " + unsupported);
                    }
                    if (values.isEmpty()) {
                        throw bad("at least one updatable field is required");
                    }
                    var update = Wrappers.<Assessment>lambdaUpdate();
                    boolean hasField = false;
                    if (values.containsKey("title")) {
                        update.set(Assessment::getTitle, requiredText(values, "title", 120));
                        hasField = true;
                    }
                    if (values.containsKey("description")) {
                        update.set(Assessment::getDescription, requiredText(values, "description", 10000));
                        hasField = true;
                    }
                    if (values.containsKey("startAt")) {
                        update.set(Assessment::getStartAt, toUtc(values.get("startAt")));
                        hasField = true;
                    }
                    if (values.containsKey("endAt")) {
                        update.set(Assessment::getEndAt, toUtc(values.get("endAt")));
                        hasField = true;
                    }
                    if (values.containsKey("allowedLanguages")) {
                        update.set(
                                Assessment::getAllowedLanguages,
                                json.writeValueAsString(languages(values.get("allowedLanguages"))));
                        hasField = true;
                    }
                    if (values.containsKey("pointsEnabled")) {
                        update.set(Assessment::getPointsEnabled, booleanField(values));
                        hasField = true;
                    }
                    if (!hasField && !values.containsKey("items")) {
                        throw bad("at least one updatable field is required");
                    }
                    update.setSql("version = version + 1")
                            .set(Assessment::getUpdatedAt, nowUtc())
                            .eq(Assessment::getId, id);
                    assessments.update(null, update);
                    if (values.containsKey("items")) {
                        var parsedItems = parseItems(values.get("items"));
                        items.delete(
                                Wrappers.<AssessmentItem>lambdaQuery()
                                        .eq(AssessmentItem::getAssessmentId, id));
                        saveItems(id, parsedItems);
                    }
                    audit(actor.userId(), "ASSESSMENT_UPDATED", id, "Updated assessment");
                    return responseOf(detailRow(id), itemRows(id));
                });
    }

    @Override
    public IdempotentResponse<Map<String, Object>> command(
            long id, Map<String, Object> request, SessionPrincipal actor, String key, String action) {
        if (request == null || request.size() != 1 || !request.containsKey("version")) {
            throw bad();
        }
        long version = version(request.get("version"));
        AssessmentStatus target =
                "publish".equals(action) ? AssessmentStatus.PUBLISHED : AssessmentStatus.CLOSED;
        String path = "/api/v1/assessments/" + id + "/" + action;
        return idem.execute(
                actor,
                "POST",
                path,
                key,
                request,
                () -> {
                    var before = locked(id);
                    requireManageDirection(actor, before.getDirectionId());
                    AssessmentStatus current = AssessmentStatus.valueOf(before.getStatus());
                    if (!states.canTransition(current, target)) {
                        throw new ApiException(409, ErrorCode.INVALID_STATE);
                    }
                    if (version != before.getVersion()) {
                        throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                    }
                    assessments.update(
                            null,
                            Wrappers.<Assessment>lambdaUpdate()
                                    .set(Assessment::getStatus, target.name())
                                    .setSql("version = version + 1")
                                    .set(Assessment::getUpdatedAt, nowUtc())
                                    .eq(Assessment::getId, id));
                    if (target == AssessmentStatus.CLOSED) {
                        // 提前关闭等同提前截止：在批草稿自动交卷判分，不留在批学生被清零。
                        answerSheets.submitAllDrafts(id);
                        // 积分改到“发布成绩”时结算，避免按自动分先发一次。
                    }
                    if (target == AssessmentStatus.PUBLISHED) {
                        var publishedProblemIds =
                                problems.selectDraftProblemIdsByAssessment(id);
                        problems.publishDraftProblemsByAssessment(id, nowUtc());
                        for (Long problemId : publishedProblemIds) {
                            auditProblem(actor.userId(), "ASSESSMENT_PROBLEM_PUBLISHED", problemId);
                        }
                        // 客观题同口径：发布即锁定，杜绝交卷后改答案翻盘。
                        questions.publishDraftQuestionsByAssessment(id, nowUtc());
                    }
                    audit(actor.userId(), "ASSESSMENT_" + target.name(), id, "Changed assessment state");
                    return IdempotentResponse.of(
                            200,
                            ApiResponse.success(responseOf(detailRow(id), itemRows(id))));
                });
    }

    @Override
    public int closeExpiredAssessments() {
        return assessments.update(
                null,
                Wrappers.<Assessment>lambdaUpdate()
                        .set(Assessment::getStatus, "CLOSED")
                        .setSql("version = version + 1")
                        .set(Assessment::getUpdatedAt, nowUtc())
                        .eq(Assessment::getStatus, "PUBLISHED")
                        .lt(Assessment::getEndAt, nowUtc()));
    }

    @Override
    public IdempotentResponse<Map<String, Object>> publishResults(
            long id, Map<String, Object> request, SessionPrincipal actor, String key) {
        if (request == null || request.size() != 1 || !request.containsKey("version")) {
            throw bad();
        }
        long version = version(request.get("version"));
        return idem.execute(
                actor,
                "POST",
                "/api/v1/assessments/" + id + "/publish-results",
                key,
                request,
                () -> {
                    var before = locked(id);
                    requireManageDirection(actor, before.getDirectionId());
                    if (version != before.getVersion()) {
                        throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                    }
                    boolean published = before.getResultsPublishedAt() != null;
                    int pending = reviews.pendingCount(id);
                    if (!QuizReviewPolicy.canPublish(before.getStatus(), published, pending)) {
                        throw new ApiException(409, ErrorCode.INVALID_STATE);
                    }
                    LocalDateTime now = nowUtc();
                    assessments.update(
                            null,
                            Wrappers.<Assessment>lambdaUpdate()
                                    .set(Assessment::getResultsPublishedAt, now)
                                    .set(Assessment::getResultsPublishedBy, actor.userId())
                                    .setSql("version = version + 1")
                                    .set(Assessment::getUpdatedAt, now)
                                    .eq(Assessment::getId, id));
                    boolean settled = Boolean.TRUE.equals(before.getPointsEnabled());
                    if (settled) {
                        pointsRewards.settle(id);
                    }
                    audit(actor.userId(), "ASSESSMENT_RESULTS_PUBLISHED", id, "Published assessment results");
                    var out = new LinkedHashMap<String, Object>();
                    out.put("publishedAt", time(now));
                    out.put("publisher", String.valueOf(actor.userId()));
                    out.put("settled", settled);
                    return IdempotentResponse.of(200, ApiResponse.success(out));
                });
    }

    // ---- 校验 ------------------------------------------------------------

    /** 可选布尔字段：缺省 false；传入时必须是真的布尔。 */
    private static boolean booleanField(Map<String, Object> request) {
        Object value = request.get("pointsEnabled");
        if (value == null) {
            return false;
        }
        if (!(value instanceof Boolean b)) {
            throw bad("pointsEnabled must be a boolean");
        }
        return b;
    }

    private long validateCreate(Map<String, Object> request) {
        if (request == null) {
            throw bad();
        }
        requiredText(request, "title", 120);
        requiredText(request, "description", 10000);
        long directionId = parseId(requiredText(request, "directionId", 19));
        var start = offset(request.get("startAt"));
        var end = offset(request.get("endAt"));
        if (!end.isAfter(start)) {
            throw bad();
        }
        languages(request.get("allowedLanguages"));
        parseItems(request.get("items"));
        return directionId;
    }

    /** 混合条目：type+refId 去重，引用必须存在且未停用，分值 1–100。 */
    private record ParsedItem(String type, long refId, int score) {}

    private List<ParsedItem> parseItems(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw bad("items must be a non-empty array");
        }
        var seen = new HashSet<String>();
        var out = new ArrayList<ParsedItem>();
        for (int index = 0; index < list.size(); index++) {
            if (!(list.get(index) instanceof Map<?, ?> item)) {
                throw bad("items[" + index + "] must be an object");
            }
            String type = String.valueOf(item.get("type"));
            if (!Set.of("PROGRAM", "QUIZ").contains(type)) {
                throw bad("items[" + index + "].type must be PROGRAM or QUIZ");
            }
            Object refIdValue = item.get("refId");
            if (!(refIdValue instanceof String refIdText)) {
                throw bad("items[" + index + "].refId must be a decimal string");
            }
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
                    || scoreNumber.intValue() > 100) {
                throw bad("items[" + index + "].score must be an integer in 1..100");
            }
            if (!seen.add(type + ":" + refId)) {
                throw bad("items[" + index + "] repeats an earlier entry; one item may only be added once");
            }
            out.add(new ParsedItem(type, refId, scoreNumber.intValue()));
        }
        return out;
    }

    private void saveItems(long assessmentId, List<ParsedItem> parsedItems) {
        int position = 1;
        for (ParsedItem item : parsedItems) {
            Long exists =
                    "PROGRAM".equals(item.type())
                            ? problems.selectCount(
                                    Wrappers.<AssessmentProblem>lambdaQuery()
                                            .eq(AssessmentProblem::getId, item.refId())
                                            .ne(AssessmentProblem::getStatus, "RETIRED"))
                            : questions.selectCount(
                                    Wrappers.<QuizQuestion>lambdaQuery()
                                            .eq(QuizQuestion::getId, item.refId())
                                            .ne(QuizQuestion::getStatus, "RETIRED"));
            if (exists == null || exists == 0) {
                throw bad(
                        "items["
                                + (position - 1)
                                + "] refers to a missing or retired "
                                + item.type()
                                + " question");
            }
            var row = new AssessmentItem();
            row.setAssessmentId(assessmentId);
            row.setPosition(position);
            row.setItemType(item.type());
            row.setProblemId("PROGRAM".equals(item.type()) ? item.refId() : null);
            row.setQuestionId("QUIZ".equals(item.type()) ? item.refId() : null);
            row.setScore(item.score());
            items.insert(row);
            position++;
        }
    }

    private void requireManageDirection(SessionPrincipal actor, long directionId) {
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return;
        }
        if ("DIRECTION_LEADER".equals(actor.role()) && actor.managedDirectionIds().contains(directionId)) {
            return;
        }
        throw new ApiException(403, ErrorCode.FORBIDDEN);
    }

    private void requireVisible(SessionPrincipal actor, AssessmentMapper.AssessmentListRow row) {
        long directionId = row.directionId();
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return;
        }
        if ("DIRECTION_LEADER".equals(actor.role()) && actor.managedDirectionIds().contains(directionId)) {
            return;
        }
        if ("STUDENT".equals(actor.role())
                && STATUSES.contains(row.status())
                && !"DRAFT".equals(row.status())
                && directionId == memberDirection(actor.memberId())) {
            return;
        }
        throw new ApiException(404, ErrorCode.NOT_FOUND);
    }

    private long memberDirection(Long memberId) {
        if (memberId == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
        var member = members.selectById(memberId);
        // 成员在册才能走到这里；无行时与旧实现的查询异常一样按运行时错误上抛。
        return member.getDirectionId();
    }

    private Assessment requireRow(long id) {
        var row = assessments.selectById(id);
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return row;
    }

    /** 详情行（联方向名，响应装配用）；与 requireRow 的 404 口径一致。 */
    private AssessmentMapper.AssessmentListRow detailRow(long id) {
        var row = assessments.selectAssessmentDetail(id);
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private Assessment locked(long id) {
        var row =
                assessments.selectOne(
                        Wrappers.<Assessment>lambdaQuery()
                                .eq(Assessment::getId, id)
                                .last("FOR UPDATE"));
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return row;
    }

    // ---- 装配 ------------------------------------------------------------

    private Map<String, Object> responseOf(
            AssessmentMapper.AssessmentListRow row,
            List<AssessmentMapper.ItemRow> itemRows) {
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(row.id()));
        out.put("title", row.title());
        out.put("description", row.description());
        out.put("directionId", String.valueOf(row.directionId()));
        out.put("directionName", row.directionName());
        out.put("status", row.status());
        out.put("pointsEnabled", Boolean.TRUE.equals(row.pointsEnabled()));
        out.put("resultsPublished", row.resultsPublishedAt() != null);
        out.put("resultsPublishedAt", time(row.resultsPublishedAt()));
        out.put("startAt", time(row.startAt()));
        out.put("endAt", time(row.endAt()));
        out.put("allowedLanguages", json.readValue(String.valueOf(row.allowedLanguages()), List.class));
        var responseItems = new ArrayList<Map<String, Object>>();
        var problemIds = new ArrayList<String>();
        for (var itemRow : itemRows) {
            var item = new LinkedHashMap<String, Object>();
            item.put("position", itemRow.position());
            item.put("type", itemRow.itemType());
            item.put("refId", String.valueOf(itemRow.refId()));
            item.put("score", itemRow.score());
            responseItems.add(item);
            if ("PROGRAM".equals(itemRow.itemType())) {
                problemIds.add(String.valueOf(itemRow.refId()));
            }
        }
        out.put("items", responseItems);
        // problemIds 为兼容旧学生视图保留的派生字段（仅程序题条目）。
        out.put("problemIds", problemIds);
        out.put("version", row.version());
        out.put("createdAt", time(row.createdAt()));
        out.put("updatedAt", time(row.updatedAt()));
        return out;
    }

    private List<AssessmentMapper.ItemRow> itemRows(long assessmentId) {
        var out = new ArrayList<AssessmentMapper.ItemRow>();
        for (var row :
                items.selectList(
                        Wrappers.<AssessmentItem>lambdaQuery()
                                .eq(AssessmentItem::getAssessmentId, assessmentId)
                                .orderByAsc(AssessmentItem::getPosition))) {
            out.add(
                    new AssessmentMapper.ItemRow(
                            row.getAssessmentId(),
                            row.getPosition(),
                            row.getItemType(),
                            row.getProblemId() != null ? row.getProblemId() : row.getQuestionId(),
                            row.getScore()));
        }
        return out;
    }

    private Map<Long, List<AssessmentMapper.ItemRow>> itemRowsByIds(List<Long> assessmentIds) {
        var out = new LinkedHashMap<Long, List<AssessmentMapper.ItemRow>>();
        if (assessmentIds.isEmpty()) {
            return out;
        }
        for (var row : assessments.selectItemRows(assessmentIds)) {
            out.computeIfAbsent(row.assessmentId(), ignored -> new ArrayList<>()).add(row);
        }
        return out;
    }

    // ---- 审计与通用 ------------------------------------------------------

    private void audit(long actorUserId, String action, long id, String summary) {
        var row = new AssessmentAudit();
        row.setActorUserId(actorUserId);
        row.setAction(action);
        row.setResourceType("ASSESSMENT");
        row.setResourceId(id);
        row.setSummary(summary);
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        audits.insert(row);
    }

    private void auditProblem(long actorUserId, String action, long id) {
        var row = new AssessmentAudit();
        row.setActorUserId(actorUserId);
        row.setAction(action);
        row.setResourceType("ASSESSMENT_PROBLEM");
        row.setResourceId(id);
        row.setSummary("Published linked problem");
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        audits.insert(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static String requiredText(Map<String, Object> request, String field, int max) {
        Object value = request.get(field);
        if (!(value instanceof String text) || text.isBlank() || text.length() > max) {
            throw bad();
        }
        return text;
    }

    private static long parseId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) {
            throw bad();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException error) {
            throw bad();
        }
    }

    private static long version(Object value) {
        if (!(value instanceof Number number) || number.longValue() < 1) {
            throw bad("version must be a positive integer");
        }
        return number.longValue();
    }

    @SuppressWarnings("unchecked")
    private static List<String> languages(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty() || list.size() > 6) {
            throw bad();
        }
        var result = new ArrayList<String>();
        for (Object item : list) {
            if (!(item instanceof String language)
                    || !Set.of("java", "python", "cpp", "javascript", "go", "rust").contains(language)) {
                throw bad();
            }
            result.add(language);
        }
        return result;
    }

    private static OffsetDateTime offset(Object value) {
        if (!(value instanceof String text)) {
            throw bad();
        }
        try {
            return OffsetDateTime.parse(text);
        } catch (RuntimeException error) {
            throw bad();
        }
    }

    private static LocalDateTime toUtc(Object value) {
        return LocalDateTime.ofInstant(offset(value).toInstant(), ZoneOffset.UTC);
    }

    private String time(LocalDateTime value) {
        if (value == null) {
            return null;
        }
        return value.toInstant(ZoneOffset.UTC)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .toOffsetDateTime()
                .toString();
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }

    /** 便于排查的 400：细节只进日志（见 GlobalExceptionHandler），响应文案仍是通用文案。 */
    private static ApiException bad(String detail) {
        return new ApiException(400, ErrorCode.INVALID_REQUEST, detail);
    }
}
