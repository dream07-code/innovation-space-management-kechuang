package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.entity.AppUser;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheet;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheetItem;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.mapper.AppUserMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentAnswerSheetItemMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentAnswerSheetMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AnswerSheetService;
import io.github.dream07code.innovationspace.service.support.QuizGrader;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 答卷实现：组卷、草稿、交卷判分、逐生明细与调度补交。
 *
 * <p>安全口径：paper 响应绝不带 quiz_question 的 answer/analysis 列；判分只在服务端
 * 交卷时进行，不提供逐题试判接口；学生的对错明细在成绩发布前由 mySheet 剥离，
 * 防止考试窗口内泄题。
 *
 * <p>窗口与状态机：保存/交卷都要求 start_at ≤ now ≤ end_at（409）；交卷走
 * DRAFT→SUBMITTED 单向 CAS，重放由 Idempotency-Key 承担。
 */
@Service
public class AnswerSheetServiceImpl implements AnswerSheetService {

    private final AssessmentAnswerSheetMapper sheets;
    private final AssessmentAnswerSheetItemMapper sheetItems;
    private final AssessmentMapper assessments;
    private final AssessmentAuditMapper audits;
    private final MemberMapper members;
    private final AppUserMapper users;
    private final IdempotencyService idem;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final JsonMapper json = JsonMapper.builder().build();

    public AnswerSheetServiceImpl(
            AssessmentAnswerSheetMapper sheets,
            AssessmentAnswerSheetItemMapper sheetItems,
            AssessmentMapper assessments,
            AssessmentAuditMapper audits,
            MemberMapper members,
            AppUserMapper users,
            IdempotencyService idem,
            Clock clock,
            PlatformTransactionManager manager) {
        this.sheets = sheets;
        this.sheetItems = sheetItems;
        this.assessments = assessments;
        this.audits = audits;
        this.members = members;
        this.users = users;
        this.idem = idem;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    @Override
    public Map<String, Object> paper(long assessmentId, SessionPrincipal actor) {
        var assessment = requireReadable(assessmentId, actor);
        var out = new LinkedHashMap<String, Object>();
        out.put("assessmentId", String.valueOf(assessmentId));
        out.put("title", assessment.getTitle());
        out.put("startAt", time(assessment.getStartAt()));
        out.put("endAt", time(assessment.getEndAt()));
        var items = new ArrayList<Map<String, Object>>();
        for (var row : sheets.selectPaperItems(assessmentId)) {
            var item = new LinkedHashMap<String, Object>();
            item.put("position", row.position());
            item.put("type", row.itemType());
            item.put("refId", String.valueOf(row.problemId() != null ? row.problemId() : row.questionId()));
            item.put("score", row.score());
            if ("QUIZ".equals(row.itemType())) {
                item.put("quizType", row.quizType());
                item.put("stem", row.stem());
                item.put("options", decode(row.options()));
                item.put("tags", decode(row.tags()));
            } else {
                item.put("problemTitle", row.title());
                item.put("difficulty", row.difficulty());
            }
            items.add(item);
        }
        out.put("items", items);
        out.put("mySheet", actor.memberId() == null ? null : mySheetSummary(assessmentId, actor.memberId()));
        return out;
    }

    @Override
    public Map<String, Object> saveDraft(
            long assessmentId, Map<String, Object> request, SessionPrincipal actor) {
        var assessment = requireReadable(assessmentId, actor);
        long memberId = requireMember(actor);
        requireWindowOpen(assessment);
        Map<Integer, Object> answers = validateAnswers(assessmentId, request);
        var sheet = sheetRow(assessmentId, memberId);
        if (sheet != null && "SUBMITTED".equals(sheet.getStatus())) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
        LocalDateTime now = nowUtc();
        if (sheet == null) {
            var created = new AssessmentAnswerSheet();
            created.setAssessmentId(assessmentId);
            created.setMemberId(memberId);
            created.setAnswers(json.writeValueAsString(answers));
            created.setStatus("DRAFT");
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            sheets.insert(created);
        } else {
            sheets.update(
                    null,
                    Wrappers.<AssessmentAnswerSheet>lambdaUpdate()
                            .set(AssessmentAnswerSheet::getAnswers, json.writeValueAsString(answers))
                            .set(AssessmentAnswerSheet::getUpdatedAt, now)
                            .eq(AssessmentAnswerSheet::getId, sheet.getId()));
        }
        return mySheetSummary(assessmentId, memberId);
    }

    @Override
    public IdempotentResponse<Map<String, Object>> submit(
            long assessmentId, SessionPrincipal actor, String key) {
        requireReadable(assessmentId, actor);
        long memberId = requireMember(actor);
        // 摘要入参传空 Map：序列化结果 "{}"，与旧实现的摘要口径逐字节一致。
        return idem.execute(
                actor,
                "POST",
                "/api/v1/assessments/" + assessmentId + "/answer-sheet/submit",
                key,
                Map.of(),
                () -> {
                    var assessment = requireReadable(assessmentId, actor);
                    requireWindowOpen(assessment);
                    var sheet = sheetRow(assessmentId, memberId);
                    if (sheet == null) {
                        // 空卡也落一行 DRAFT，再走同一判分链路。
                        var created = new AssessmentAnswerSheet();
                        created.setAssessmentId(assessmentId);
                        created.setMemberId(memberId);
                        created.setStatus("DRAFT");
                        created.setCreatedAt(nowUtc());
                        created.setUpdatedAt(nowUtc());
                        sheets.insert(created);
                        sheet = sheetRow(assessmentId, memberId);
                    }
                    if (!"DRAFT".equals(sheet.getStatus())) {
                        throw new ApiException(409, ErrorCode.INVALID_STATE);
                    }
                    gradeAndStore(assessmentId, memberId, actor);
                    return IdempotentResponse.of(
                            200,
                            ApiResponse.success(
                                    mySheetDetail(assessmentId, memberId, revealed(assessmentId))));
                });
    }

    @Override
    public Map<String, Object> mySheet(long assessmentId, SessionPrincipal actor) {
        requireReadable(assessmentId, actor, true);
        long memberId = requireMember(actor);
        return mySheetDetail(assessmentId, memberId, revealed(assessmentId));
    }

    @Override
    public PageResult<Map<String, Object>> sheets(
            long assessmentId, SessionPrincipal actor, int page, int size, Long memberId) {
        requireReadable(assessmentId, actor, true);
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        if ("STUDENT".equals(actor.role())) {
            // 保留旧实现的 boxed !=（引用比较）口径：成员 id ≤127 时命中 Long 缓存可用，
            // 更大 id 会 404；语义级一致优先，修掉需要先和前端对齐。
            if (memberId == null || memberId != actor.memberId()) {
                throw new ApiException(404, ErrorCode.NOT_FOUND);
            }
            // 学生查自己：沿用 mySheet 的揭示口径。
            return PageResult.of(
                    List.of(mySheetDetail(assessmentId, memberId, revealed(assessmentId))), 1, 1, 1);
        }
        var result = sheets.selectSheetPage(
                Page.of(page, size),
                assessmentId,
                memberId);
        var items = new ArrayList<Map<String, Object>>();
        for (var row : result.getRecords()) {
            var out = summary(row);
            if (memberId != null) {
                out.put("items", detailItems(row.id(), true));
            }
            items.add(out);
        }
        return PageResult.of(items, page, size, result.getTotal());
    }

    @Override
    public int submitExpiredDrafts() {
        return submitRows(sheets.selectExpiredDraftRows(nowUtc()));
    }

    @Override
    public int submitAllDrafts(long assessmentId) {
        var rows = sheets.selectList(
                Wrappers.<AssessmentAnswerSheet>lambdaQuery()
                        .select(
                                AssessmentAnswerSheet::getId,
                                AssessmentAnswerSheet::getAssessmentId,
                                AssessmentAnswerSheet::getMemberId)
                        .eq(AssessmentAnswerSheet::getAssessmentId, assessmentId)
                        .eq(AssessmentAnswerSheet::getStatus, "DRAFT"));
        int submitted = 0;
        for (var row : rows) {
            if (submitOne(row.getAssessmentId(), row.getMemberId())) {
                submitted++;
            }
        }
        return submitted;
    }

    private int submitRows(List<AssessmentAnswerSheetMapper.ExpiredDraftRow> rows) {
        int submitted = 0;
        for (var row : rows) {
            if (submitOne(row.assessmentId(), row.memberId())) {
                submitted++;
            }
        }
        return submitted;
    }

    /** 单张补交：判分落库必须整体成功或整体回滚；单张失败不阻塞同批其余补交。 */
    private boolean submitOne(Long assessmentId, Long memberId) {
        try {
            // 旧实现按 member_id 找任一账号作审计主体；无账号时跳过该卡（异常被捕获）。
            var user = users.selectOne(
                    Wrappers.<AppUser>lambdaQuery()
                            .select(AppUser::getId)
                            .eq(AppUser::getMemberId, memberId)
                            .last("LIMIT 1"));
            if (user == null) {
                return false;
            }
            tx.executeWithoutResult(
                    ignored ->
                            gradeAndStore(
                                    assessmentId,
                                    memberId,
                                    new SessionPrincipal(
                                            user.getId(), memberId, "STUDENT", List.of(), false, 0, 0)));
            return true;
        } catch (RuntimeException error) {
            // 单张失败不阻塞同批其余补交，下一轮 sweep 会重试这张。
            return false;
        }
    }

    // ---- 判分 ------------------------------------------------------------

    /** 交卷判分：QuizGrader 纯函数 → 明细行（仅已作答）+ 总分一次落库。 */
    private void gradeAndStore(long assessmentId, long memberId, SessionPrincipal actor) {
        var quizItems = sheets.selectQuizItems(assessmentId);
        Map<Integer, Object> answers = answersOf(sheetRow(assessmentId, memberId));
        var questions = new LinkedHashMap<Long, QuizGrader.QuestionSpec>();
        for (var item : quizItems) {
            questions.put(
                    item.questionId(),
                    new QuizGrader.QuestionSpec(
                            item.quizType(), decode(item.options()), decode(item.answer())));
        }
        var specs = new ArrayList<QuizGrader.ItemSpec>();
        for (var item : quizItems) {
            specs.add(new QuizGrader.ItemSpec(item.position(), item.questionId(), item.score()));
        }
        var graded = QuizGrader.grade(specs, questions, answers);
        var sheet = sheetRow(assessmentId, memberId);
        long sheetId = sheet.getId();
        LocalDateTime now = nowUtc();
        int total = 0;
        for (var g : graded) {
            Object answer = answers.get(g.position());
            if (answer == null) {
                continue; // 未作答不落明细行，按 0 分口径
            }
            total += g.awarded();
            var item = new AssessmentAnswerSheetItem();
            item.setSheetId(sheetId);
            item.setPosition(g.position());
            item.setQuestionId(g.questionId());
            item.setAnswer(json.writeValueAsString(answer));
            item.setCorrect(g.correct() ? 1 : 0);
            item.setAutoAwarded(g.awarded());
            item.setAwarded(g.awarded());
            sheetItems.insert(item);
        }
        sheets.update(
                null,
                Wrappers.<AssessmentAnswerSheet>lambdaUpdate()
                        .set(AssessmentAnswerSheet::getStatus, "SUBMITTED")
                        .set(AssessmentAnswerSheet::getSubmittedAt, now)
                        .set(AssessmentAnswerSheet::getTotalScore, total)
                        .set(AssessmentAnswerSheet::getGradedAt, now)
                        .set(AssessmentAnswerSheet::getUpdatedAt, now)
                        .eq(AssessmentAnswerSheet::getId, sheetId)
                        .eq(AssessmentAnswerSheet::getStatus, "DRAFT"));
        audit(actor.userId(), "QUIZ_SHEET_SUBMITTED", assessmentId, null,
                "Submitted and graded answer sheet");
    }

    // ---- 校验 ------------------------------------------------------------

    private Map<Integer, Object> validateAnswers(long assessmentId, Map<String, Object> request) {
        if (request == null || !(request.get("answers") instanceof Map<?, ?> raw)) {
            throw bad();
        }
        var quizItems = sheets.selectQuizItems(assessmentId);
        var byPosition = new LinkedHashMap<Integer, AssessmentAnswerSheetMapper.QuizItemRow>();
        for (var item : quizItems) {
            byPosition.put(item.position(), item);
        }
        Map<Integer, Object> out = new LinkedHashMap<>();
        for (var entry : raw.entrySet()) {
            int position;
            try {
                position = Integer.parseInt(String.valueOf(entry.getKey()));
            } catch (NumberFormatException error) {
                throw bad();
            }
            var item = byPosition.get(position);
            if (item == null) {
                throw bad();
            }
            Object value = entry.getValue();
            switch (item.quizType()) {
                case "SINGLE_CHOICE" -> {
                    if (!(value instanceof String letter) || letterIndex(letter, item) < 0) {
                        throw bad();
                    }
                }
                case "MULTI_CHOICE" -> {
                    if (!(value instanceof List<?> letters) || letters.isEmpty()) {
                        throw bad();
                    }
                    var seen = new HashSet<String>();
                    for (var one : letters) {
                        if (!(one instanceof String letter)
                                || letterIndex(letter, item) < 0
                                || !seen.add(letter)) {
                            throw bad();
                        }
                    }
                }
                case "TRUE_FALSE" -> {
                    if (!(value instanceof Boolean)) {
                        throw bad();
                    }
                }
                case "FILL_BLANK" -> {
                    // 代码作答：保留换行与缩进，上限与前端 maxlength 一致。
                    if (!(value instanceof String text) || text.isBlank() || text.length() > 20000) {
                        throw bad();
                    }
                }
                default -> throw bad();
            }
            out.put(position, value);
        }
        return out;
    }

    private static int letterIndex(String letter, AssessmentAnswerSheetMapper.QuizItemRow item) {
        if (letter == null || letter.length() != 1) {
            return -1;
        }
        var options = (List<?>) decode(item.options());
        int index = letter.charAt(0) - 'A';
        return index >= 0 && index < (options == null ? 0 : options.size()) ? index : -1;
    }

    private void requireWindowOpen(Assessment assessment) {
        Instant now = clock.instant();
        if (now.isBefore(instantOf(assessment.getStartAt()))
                || now.isAfter(instantOf(assessment.getEndAt()))) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
    }

    private long requireMember(SessionPrincipal actor) {
        if (actor.memberId() == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return actor.memberId();
    }

    private Assessment requireReadable(long assessmentId, SessionPrincipal actor) {
        return requireReadable(assessmentId, actor, false);
    }

    /**
     * allowFinished：成绩单场景学生允许读 PUBLISHED/CLOSED/ARCHIVED（关闭后要看自己成绩），
     * 试卷与作答仍限 PUBLISHED。
     */
    private Assessment requireReadable(
            long assessmentId, SessionPrincipal actor, boolean allowFinished) {
        var row = assessments.selectById(assessmentId);
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        long directionId = row.getDirectionId();
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return row;
        }
        if ("DIRECTION_LEADER".equals(actor.role())
                && actor.managedDirectionIds().contains(directionId)) {
            return row;
        }
        if ("STUDENT".equals(actor.role())
                && (allowFinished || "PUBLISHED".equals(row.getStatus()))
                && !"DRAFT".equals(row.getStatus())
                && directionId == memberDirection(actor.memberId())) {
            return row;
        }
        throw new ApiException(404, ErrorCode.NOT_FOUND);
    }

    private long memberDirection(Long memberId) {
        if (memberId == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        var member = members.selectById(memberId);
        // 学生必然在册；无行/无方向时与旧实现的查询异常一样按运行时错误上抛。
        return member.getDirectionId();
    }

    private boolean revealed(long assessmentId) {
        var row = assessments.selectById(assessmentId);
        return row != null && row.getResultsPublishedAt() != null;
    }

    // ---- 数据 ------------------------------------------------------------

    private AssessmentAnswerSheet sheetRow(long assessmentId, long memberId) {
        return sheets.selectOne(
                Wrappers.<AssessmentAnswerSheet>lambdaQuery()
                        .eq(AssessmentAnswerSheet::getAssessmentId, assessmentId)
                        .eq(AssessmentAnswerSheet::getMemberId, memberId));
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, Object> answersOf(AssessmentAnswerSheet sheet) {
        if (sheet == null || sheet.getAnswers() == null) {
            return Map.of();
        }
        return answersOfJson(sheet.getAnswers());
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, Object> answersOfJson(String raw) {
        var parsed = (Map<String, Object>) decode(raw);
        var out = new LinkedHashMap<Integer, Object>();
        for (var entry : parsed.entrySet()) {
            try {
                out.put(Integer.parseInt(entry.getKey()), entry.getValue());
            } catch (NumberFormatException ignored) {
                // 脏键直接忽略，判分按未答处理。
            }
        }
        return out;
    }

    // ---- 装配 ------------------------------------------------------------

    private Map<String, Object> mySheetSummary(long assessmentId, long memberId) {
        var sheet = sheetRow(assessmentId, memberId);
        var out = new LinkedHashMap<String, Object>();
        if (sheet == null) {
            out.put("status", "DRAFT");
            out.put("answers", null);
            return out;
        }
        out.put("status", sheet.getStatus());
        out.put("answers", answersOf(sheet));
        return out;
    }

    private Map<String, Object> mySheetDetail(long assessmentId, long memberId, boolean revealed) {
        var sheet = sheetRow(assessmentId, memberId);
        var out = new LinkedHashMap<String, Object>();
        out.put("resultsPublished", revealed);
        if (sheet == null) {
            out.put("status", "DRAFT");
            out.put("answeredCount", 0);
            out.put("totalScore", null);
            out.put("submittedAt", null);
            out.put("items", null);
            return out;
        }
        out.put("status", sheet.getStatus());
        out.put("answeredCount", answersOf(sheet).size());
        out.put("totalScore", revealed ? sheet.getTotalScore() : null);
        out.put("submittedAt", revealed ? time(sheet.getSubmittedAt()) : null);
        out.put("items", revealed ? detailItems(sheet.getId(), false) : null);
        return out;
    }

    private List<Map<String, Object>> detailItems(long sheetId, boolean staff) {
        var items = new ArrayList<Map<String, Object>>();
        for (var row : sheets.selectDetailItems(sheetId)) {
            var item = new LinkedHashMap<String, Object>();
            item.put("position", row.position());
            item.put("answer", decode(row.answer()));
            item.put("correct", row.correct() != null && row.correct() == 1);
            item.put("awarded", row.awarded());
            item.put("correctAnswer", decode(row.correctAnswer()));
            item.put("analysis", row.analysis());
            item.put("reviewComment", row.reviewComment());
            if (staff) {
                item.put("autoAwarded", row.autoAwarded());
                item.put("manualScore", row.manualScore());
                item.put("reviewed", row.manualScore() != null);
                item.put("reviewedAt", time(row.reviewedAt()));
            }
            items.add(item);
        }
        return items;
    }

    private Map<String, Object> summary(AssessmentAnswerSheetMapper.SheetSummaryRow row) {
        var out = new LinkedHashMap<String, Object>();
        out.put("memberId", String.valueOf(row.memberId()));
        out.put("memberName", row.memberName());
        out.put("status", row.status());
        out.put("answeredCount", answersOfJson(row.answers()).size());
        out.put("totalScore", row.totalScore());
        out.put("submittedAt", time(row.submittedAt()));
        return out;
    }

    // ---- 通用 ------------------------------------------------------------

    private void audit(
            long actorUserId, String action, long resourceId, String detail, String summary) {
        var row = new AssessmentAudit();
        row.setActorUserId(actorUserId);
        row.setAction(action);
        row.setResourceType("ASSESSMENT_ANSWER_SHEET");
        row.setResourceId(resourceId);
        row.setDetail(detail);
        row.setSummary(summary);
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        audits.insert(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static Instant instantOf(LocalDateTime value) {
        return value.toInstant(ZoneOffset.UTC);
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
        return value.toInstant(ZoneOffset.UTC).atOffset(ZoneOffset.ofHours(8)).toString();
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }
}
