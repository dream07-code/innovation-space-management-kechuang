package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheet;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheetItem;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.mapper.AssessmentAnswerSheetItemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentAnswerSheetMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.QuizReviewService;
import io.github.dream07code.innovationspace.service.support.QuizReviewPolicy;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 填空题人工阅卷实现。
 *
 * <p>口径：交卷时的自动分保存在 auto_awarded，人工分一旦写入即以 manual_score 覆盖 awarded；
 * 撤销人工分回退到自动分。总分始终由明细 SUM(awarded) 重算，不直接累加。
 */
@Service
public class QuizReviewServiceImpl implements QuizReviewService {

    private static final int MAX_BATCH = 200;
    private static final Set<String> FILTERS = Set.of("all", "pending", "auto_zero", "manual");

    private final AssessmentAnswerSheetItemMapper sheetItems;
    private final AssessmentAnswerSheetMapper sheets;
    private final AssessmentMapper assessments;
    private final AssessmentAuditMapper audits;
    private final IdempotencyService idem;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();

    public QuizReviewServiceImpl(
            AssessmentAnswerSheetItemMapper sheetItems,
            AssessmentAnswerSheetMapper sheets,
            AssessmentMapper assessments,
            AssessmentAuditMapper audits,
            IdempotencyService idem,
            Clock clock) {
        this.sheetItems = sheetItems;
        this.sheets = sheets;
        this.assessments = assessments;
        this.audits = audits;
        this.idem = idem;
        this.clock = clock;
    }

    @Override
    public Map<String, Object> review(
            long assessmentId,
            long questionId,
            String filter,
            int page,
            int size,
            SessionPrincipal actor) {
        var assessment = requireManage(assessmentId, actor);
        requireGradable(assessment);
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        String mode = filter == null || filter.isBlank() ? "all" : filter;
        if (!FILTERS.contains(mode)) {
            throw bad();
        }

        var question = questionItem(assessmentId, questionId);
        int position = question.position();

        var result =
                sheetItems.selectReviewPage(Page.of(page, size), position, assessmentId, mode);
        int submitted = sheetItems.countSubmittedSheets(assessmentId);
        int graded = sheetItems.countGradedForPosition(position, assessmentId);

        var items = new ArrayList<Map<String, Object>>();
        for (var row : result.getRecords()) {
            items.add(reviewRow(row));
        }

        var out = new LinkedHashMap<String, Object>();
        var meta = new LinkedHashMap<String, Object>();
        meta.put("id", String.valueOf(assessmentId));
        meta.put("title", assessment.getTitle());
        meta.put("status", assessment.getStatus());
        meta.put("directionId", String.valueOf(assessment.getDirectionId()));
        meta.put("resultsPublished", assessment.getResultsPublishedAt() != null);
        out.put("assessment", meta);
        var questionOut = new LinkedHashMap<String, Object>();
        questionOut.put("position", position);
        questionOut.put("questionId", String.valueOf(questionId));
        questionOut.put("stem", question.stem());
        questionOut.put("score", question.score());
        questionOut.put("referenceAnswers", decode(question.answer()));
        questionOut.put("analysis", question.analysis());
        out.put("question", questionOut);
        out.put("progress", Map.of("graded", graded, "total", submitted));
        out.put("items", items);
        out.put("page", page);
        out.put("size", size);
        out.put("total", result.getTotal());
        return out;
    }

    @Override
    public Map<String, Object> summary(long assessmentId, SessionPrincipal actor) {
        var assessment = requireManage(assessmentId, actor);
        int pending = pendingCount(assessmentId);
        int submitted = sheetItems.countSubmittedSheets(assessmentId);
        // 题目清单随进度一次下发：阅卷页不必再逐题回查题库（远程网络下 N 次串行请求会拖到分钟级）。
        var questions = fillBlankQuestions(assessmentId);
        int graded = sheetItems.countGradedFillBlankItems(assessmentId);
        boolean published = assessment.getResultsPublishedAt() != null;
        var out = new LinkedHashMap<String, Object>();
        var meta = new LinkedHashMap<String, Object>();
        meta.put("id", String.valueOf(assessmentId));
        meta.put("title", assessment.getTitle());
        meta.put("status", assessment.getStatus());
        meta.put("resultsPublished", published);
        out.put("assessment", meta);
        out.put("questions", questions);
        out.put("totalItems", submitted * questions.size());
        out.put("gradedItems", graded);
        out.put("pendingItems", pending);
        out.put("submittedSheets", submitted);
        out.put("resultsPublished", published);
        out.put(
                "canPublish",
                QuizReviewPolicy.canPublish(assessment.getStatus(), published, pending));
        out.put("pointsEnabled", Boolean.TRUE.equals(assessment.getPointsEnabled()));
        return out;
    }

    @Override
    public int pendingCount(long assessmentId) {
        return sheetItems.pendingFillBlankCount(assessmentId);
    }

    @Override
    public IdempotentResponse<Map<String, Object>> grade(
            long assessmentId, Map<String, Object> request, SessionPrincipal actor, String key) {
        requireManage(assessmentId, actor);
        validateBatch(request);
        return idem.execute(
                actor,
                "POST",
                "/api/v1/assessments/" + assessmentId + "/quiz-review/scores",
                key,
                request,
                () -> {
                    // 与发布成绩互斥：先锁考核行，避免发布提交后仍能改分。
                    lockAssessment(assessmentId);
                    var assessment = requireManage(assessmentId, actor);
                    requireGradable(assessment);
                    var scores = fillBlankScores(assessmentId);
                    var sheetTotals = new LinkedHashMap<Long, Integer>();
                    var reviewed = new LinkedHashSet<Long>();
                    for (var raw : items(request)) {
                        var entry = asMap(raw);
                        long sheetId = idField(entry, "sheetId");
                        int position = intField(entry, "position");
                        int score = intField(entry, "score");
                        long version = longField(entry, "version");
                        String comment = comment(entry.get("comment"));
                        Integer max = scores.get(position);
                        if (max == null) {
                            throw bad();
                        }
                        if (score < 0 || score > max) {
                            throw bad();
                        }
                        requireSubmittedSheet(assessmentId, sheetId);
                        var detail = detailRow(sheetId, position);
                        if (detail == null) {
                            throw bad();
                        }
                        long currentVersion = detail.getVersion();
                        if (currentVersion != version) {
                            throw conflict();
                        }
                        int updated =
                                sheetItems.update(
                                        null,
                                        Wrappers.<AssessmentAnswerSheetItem>lambdaUpdate()
                                                .set(AssessmentAnswerSheetItem::getManualScore, score)
                                                .set(AssessmentAnswerSheetItem::getAwarded, score)
                                                .set(AssessmentAnswerSheetItem::getReviewComment, comment)
                                                .set(AssessmentAnswerSheetItem::getReviewedBy, actor.userId())
                                                .set(AssessmentAnswerSheetItem::getReviewedAt, nowUtc())
                                                .setSql("version = version + 1")
                                                .eq(AssessmentAnswerSheetItem::getSheetId, sheetId)
                                                .eq(AssessmentAnswerSheetItem::getPosition, position)
                                                .eq(AssessmentAnswerSheetItem::getVersion, version));
                        if (updated == 0) {
                            throw conflict();
                        }
                        audit(
                                actor,
                                "QUIZ_ITEM_MANUAL_GRADED",
                                sheetId,
                                Map.of(
                                        "position", position,
                                        "autoAwarded", detail.getAutoAwarded(),
                                        "beforeAwarded", detail.getAwarded(),
                                        "manualScore", score,
                                        "version", version + 1),
                                "Grade fill-blank item " + position + " of sheet " + sheetId);
                        reviewed.add(sheetId);
                        sheetTotals.put(sheetId, recomputeTotal(sheetId));
                    }
                    var out = new LinkedHashMap<String, Object>();
                    out.put("updated", reviewed.size());
                    var sheetsOut = new ArrayList<Map<String, Object>>();
                    for (var entry : sheetTotals.entrySet()) {
                        sheetsOut.add(
                                Map.of(
                                        "sheetId", String.valueOf(entry.getKey()),
                                        "totalScore", entry.getValue()));
                    }
                    out.put("sheets", sheetsOut);
                    return IdempotentResponse.of(200, ApiResponse.success(out));
                });
    }

    @Override
    public IdempotentResponse<Map<String, Object>> revoke(
            long assessmentId,
            long sheetId,
            int position,
            Map<String, Object> request,
            SessionPrincipal actor,
            String key) {
        requireManage(assessmentId, actor);
        if (request == null || request.size() != 1 || !request.containsKey("version")) {
            throw bad();
        }
        long version = longField(request, "version");
        return idem.execute(
                actor,
                "POST",
                "/api/v1/assessments/" + assessmentId + "/quiz-review/scores/" + sheetId + "/"
                        + position + "/revoke",
                key,
                request,
                () -> {
                    lockAssessment(assessmentId);
                    var assessment = requireManage(assessmentId, actor);
                    requireGradable(assessment);
                    if (!fillBlankScores(assessmentId).containsKey(position)) {
                        throw bad();
                    }
                    requireSubmittedSheet(assessmentId, sheetId);
                    var detail = detailRow(sheetId, position);
                    if (detail == null || detail.getManualScore() == null) {
                        throw bad();
                    }
                    if (detail.getVersion() != version) {
                        throw conflict();
                    }
                    int updated =
                            sheetItems.update(
                                    null,
                                    Wrappers.<AssessmentAnswerSheetItem>lambdaUpdate()
                                            .set(AssessmentAnswerSheetItem::getManualScore, null)
                                            .setSql("awarded = auto_awarded")
                                            .set(AssessmentAnswerSheetItem::getReviewComment, null)
                                            .set(AssessmentAnswerSheetItem::getReviewedBy, null)
                                            .set(AssessmentAnswerSheetItem::getReviewedAt, null)
                                            .setSql("version = version + 1")
                                            .eq(AssessmentAnswerSheetItem::getSheetId, sheetId)
                                            .eq(AssessmentAnswerSheetItem::getPosition, position)
                                            .eq(AssessmentAnswerSheetItem::getVersion, version));
                    if (updated == 0) {
                        throw conflict();
                    }
                    int total = recomputeTotal(sheetId);
                    audit(
                            actor,
                            "QUIZ_ITEM_MANUAL_REVOKED",
                            sheetId,
                            Map.of("position", position, "version", version + 1),
                            "Revoke manual score of item " + position + " on sheet " + sheetId);
                    return IdempotentResponse.of(
                            200,
                            ApiResponse.success(
                                    Map.of(
                                            "sheetId", String.valueOf(sheetId),
                                            "position", position,
                                            "totalScore", total)));
                });
    }

    // ---- 查询辅助 --------------------------------------------------------

    private void lockAssessment(long assessmentId) {
        var locked =
                assessments.selectOne(
                        Wrappers.<Assessment>lambdaQuery()
                                .select(Assessment::getId)
                                .eq(Assessment::getId, assessmentId)
                                .last("FOR UPDATE"));
        if (locked == null) {
            throw notFound();
        }
    }

    private Assessment requireManage(long assessmentId, SessionPrincipal actor) {
        var row = assessments.selectById(assessmentId);
        if (row == null) {
            throw notFound();
        }
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return row;
        }
        if ("DIRECTION_LEADER".equals(actor.role())
                && actor.managedDirectionIds().contains(row.getDirectionId())) {
            return row;
        }
        throw notFound();
    }

    private void requireGradable(Assessment assessment) {
        if (!QuizReviewPolicy.canGrade(
                assessment.getStatus(), assessment.getResultsPublishedAt() != null)) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
    }

    private AssessmentAnswerSheetItemMapper.ReviewQuestionRow questionItem(
            long assessmentId, long questionId) {
        var row = sheetItems.selectReviewQuestion(assessmentId, questionId);
        if (row == null) {
            throw notFound();
        }
        if (!"FILL_BLANK".equals(row.type())) {
            throw bad();
        }
        return row;
    }

    private Map<String, Object> reviewRow(AssessmentAnswerSheetItemMapper.ReviewRow row) {
        boolean answered = row.detailSheetId() != null;
        var out = new LinkedHashMap<String, Object>();
        out.put("sheetId", String.valueOf(row.sheetId()));
        out.put("memberId", String.valueOf(row.memberId()));
        out.put("memberName", row.memberName());
        out.put("studentNo", row.studentNo());
        out.put("answer", answered ? decode(row.answer()) : null);
        out.put("answered", answered);
        out.put("autoAwarded", answered ? row.autoAwarded() : 0);
        out.put("awarded", answered ? row.awarded() : 0);
        out.put("manualScore", row.manualScore());
        out.put("reviewed", row.manualScore() != null);
        out.put("comment", row.reviewComment());
        out.put("version", answered ? row.version() : null);
        out.put("reviewedAt", time(row.reviewedAt()));
        return out;
    }

    private AssessmentAnswerSheetItem detailRow(long sheetId, int position) {
        return sheetItems.selectOne(
                Wrappers.<AssessmentAnswerSheetItem>lambdaQuery()
                        .eq(AssessmentAnswerSheetItem::getSheetId, sheetId)
                        .eq(AssessmentAnswerSheetItem::getPosition, position));
    }

    private void requireSubmittedSheet(long assessmentId, long sheetId) {
        Long count =
                sheets.selectCount(
                        Wrappers.<AssessmentAnswerSheet>lambdaQuery()
                                .eq(AssessmentAnswerSheet::getId, sheetId)
                                .eq(AssessmentAnswerSheet::getAssessmentId, assessmentId)
                                .eq(AssessmentAnswerSheet::getStatus, "SUBMITTED"));
        if (count == null || count == 0) {
            throw notFound();
        }
    }

    private int recomputeTotal(long sheetId) {
        // 与旧实现一致：重算前先锁答卷行，避免并发交卷/阅卷互相覆盖。
        sheets.selectOne(
                Wrappers.<AssessmentAnswerSheet>lambdaQuery()
                        .select(AssessmentAnswerSheet::getId)
                        .eq(AssessmentAnswerSheet::getId, sheetId)
                        .last("FOR UPDATE"));
        sheets.recomputeTotal(sheetId);
        var row = sheets.selectById(sheetId);
        return row != null && row.getTotalScore() != null ? row.getTotalScore() : 0;
    }

    private Map<Integer, Integer> fillBlankScores(long assessmentId) {
        var map = new LinkedHashMap<Integer, Integer>();
        for (var row : sheetItems.selectFillBlankScores(assessmentId)) {
            map.put(row.position(), row.score());
        }
        return map;
    }

    /** 本场全部填空题（含完整题干与参考答案），供阅卷页选择题目与展示原题。 */
    private List<Map<String, Object>> fillBlankQuestions(long assessmentId) {
        var out = new ArrayList<Map<String, Object>>();
        for (var row : sheetItems.selectFillBlankQuestions(assessmentId)) {
            var item = new LinkedHashMap<String, Object>();
            item.put("position", row.position());
            item.put("questionId", String.valueOf(row.questionId()));
            item.put("stem", row.stem());
            item.put("score", row.score());
            item.put("referenceAnswers", row.answer() == null ? List.of() : decode(row.answer()));
            item.put("analysis", row.analysis());
            out.add(item);
        }
        return out;
    }

    // ---- 请求校验 --------------------------------------------------------

    private static void validateBatch(Map<String, Object> request) {
        if (request == null || request.size() != 1 || !(request.get("items") instanceof List<?> items)) {
            throw bad();
        }
        if (items.isEmpty() || items.size() > MAX_BATCH) {
            throw bad();
        }
    }

    private static List<?> items(Map<String, Object> request) {
        return (List<?>) request.get("items");
    }

    private static Map<?, ?> asMap(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            throw bad();
        }
        return map;
    }

    private static long idField(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) {
            throw bad();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException error) {
            throw bad();
        }
    }

    private static int intField(Map<?, ?> map, String key) {
        long value = longField(map, key);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw bad();
        }
        return (int) value;
    }

    private static long longField(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && text.matches("-?\\d+")) {
            return Long.parseLong(text);
        }
        throw bad();
    }

    private static String comment(Object raw) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text)) {
            throw bad();
        }
        String trimmed = text.trim();
        if (trimmed.length() > 500) {
            throw bad();
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void audit(
            SessionPrincipal actor,
            String action,
            long sheetId,
            Map<String, Object> detail,
            String summary) {
        var row = new AssessmentAudit();
        row.setActorUserId(actor.userId());
        row.setAction(action);
        row.setResourceType("ASSESSMENT_ANSWER_SHEET_ITEM");
        row.setResourceId(sheetId);
        row.setDetail(json.writeValueAsString(detail));
        row.setSummary(summary);
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        audits.insert(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    @SuppressWarnings("unchecked")
    private static <T> T decode(String raw) {
        if (raw == null || "null".equals(raw)) {
            return null;
        }
        return (T) JsonMapper.builder().build().readValue(raw, Object.class);
    }

    private String time(LocalDateTime value) {
        if (value == null) {
            return null;
        }
        return OffsetDateTime.ofInstant(value.toInstant(ZoneOffset.UTC), ZoneOffset.ofHours(8))
                .toString();
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }

    private static ApiException notFound() {
        return new ApiException(404, ErrorCode.NOT_FOUND);
    }

    private static ApiException conflict() {
        return new ApiException(409, ErrorCode.VERSION_CONFLICT);
    }
}
