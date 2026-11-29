package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.entity.QuizQuestion;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.QuizQuestionMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.QuizQuestionService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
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
 * 客观题库实现。
 *
 * <p>保密口径：客观题是考试材料，学生端没有任何入口——本服务所有操作对 STUDENT
 * 一律按不存在处理（404）。题库全院共享，负责人与管理员均可维护。
 *
 * <p>校验矩阵与判分契约对齐（后端 QuizGrader / 前端 quizImport）：
 * 单选=一个界内字母；多选=1–6 个去重字母（落库升序）；判断=布尔且无选项；
 * 填空=1–10 个非空备选答案。
 */
@Service
public class QuizQuestionServiceImpl implements QuizQuestionService {
    private static final Set<String> TYPES =
            Set.of("SINGLE_CHOICE", "MULTI_CHOICE", "TRUE_FALSE", "FILL_BLANK");
    private static final Set<String> STATUSES = Set.of("DRAFT", "PUBLISHED", "RETIRED");

    private final QuizQuestionMapper questions;
    private final AssessmentAuditMapper audits;
    private final IdempotencyService idem;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();

    public QuizQuestionServiceImpl(
            QuizQuestionMapper questions,
            AssessmentAuditMapper audits,
            IdempotencyService idem,
            Clock clock) {
        this.questions = questions;
        this.audits = audits;
        this.idem = idem;
        this.clock = clock;
    }

    @Override
    public IdempotentResponse<Map<String, Object>> create(
            Map<String, Object> request, SessionPrincipal actor, String key) {
        requireStaff(actor);
        Validated validated = validate(request, null);
        return idem.execute(
                actor,
                "POST",
                "/api/v1/quiz-questions",
                key,
                request,
                () -> {
                    var row = new QuizQuestion();
                    row.setType(validated.type());
                    row.setStem(validated.stem());
                    row.setOptions(validated.optionsJson());
                    row.setAnswer(validated.answerJson());
                    row.setAnalysis(validated.analysisJson());
                    row.setTags(validated.tagsJson());
                    row.setStatus("DRAFT");
                    row.setCreatedBy(actor.userId());
                    LocalDateTime now = nowUtc();
                    row.setCreatedAt(now);
                    row.setUpdatedAt(now);
                    questions.insert(row); // MP 回填 AUTO 主键
                    long id = row.getId();
                    audit(actor.userId(), "QUIZ_QUESTION_CREATED", id, "Created quiz question");
                    return IdempotentResponse.of(201, ApiResponse.success(responseOf(requireRow(id))));
                });
    }

    @Override
    public Map<String, Object> get(long id, SessionPrincipal actor) {
        requireStaff(actor);
        return responseOf(requireRow(id));
    }

    @Override
    public PageResult<Map<String, Object>> list(
            SessionPrincipal actor,
            int page,
            int size,
            String type,
            String status,
            String keyword,
            String ids) {
        requireStaff(actor);
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        if (type != null && !TYPES.contains(type)) {
            throw bad();
        }
        if (status != null && !STATUSES.contains(status)) {
            throw bad();
        }
        // 考核详情按挂题 id 精准回填标题；客观题库同样是 id DESC 分页，整页拉取会漏老题。
        var result =
                questions.selectQuestionPage(
                        Page.of(page, size), parseIds(ids), type, status, trimmed(keyword));
        var items = new ArrayList<Map<String, Object>>();
        for (var row : result.getRecords()) {
            items.add(responseOf(row));
        }
        return PageResult.of(items, page, size, result.getTotal());
    }

    @Override
    public Map<String, Object> update(long id, Map<String, Object> request, SessionPrincipal actor) {
        requireStaff(actor);
        var row = requireRow(id);
        if (!"DRAFT".equals(row.getStatus())) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
        if (request.containsKey("type") && !request.get("type").equals(row.getType())) {
            throw bad();
        }
        Validated validated = validate(request, row);
        questions.update(
                null,
                Wrappers.<QuizQuestion>lambdaUpdate()
                        .set(QuizQuestion::getStem, validated.stem())
                        .set(QuizQuestion::getOptions, validated.optionsJson())
                        .set(QuizQuestion::getAnswer, validated.answerJson())
                        .set(QuizQuestion::getAnalysis, validated.analysisJson())
                        .set(QuizQuestion::getTags, validated.tagsJson())
                        .set(QuizQuestion::getUpdatedAt, nowUtc())
                        .eq(QuizQuestion::getId, id));
        audit(actor.userId(), "QUIZ_QUESTION_UPDATED", id, "Updated quiz question");
        return responseOf(requireRow(id));
    }

    @Override
    public IdempotentResponse<Map<String, Object>> retire(
            long id, Map<String, Object> request, SessionPrincipal actor, String key) {
        requireStaff(actor);
        return idem.execute(
                actor,
                "POST",
                "/api/v1/quiz-questions/" + id + "/retire",
                key,
                request,
                () -> {
                    var row = requireRow(id);
                    if (!"RETIRED".equals(row.getStatus())) {
                        questions.update(
                                null,
                                Wrappers.<QuizQuestion>lambdaUpdate()
                                        .set(QuizQuestion::getStatus, "RETIRED")
                                        .set(QuizQuestion::getUpdatedAt, nowUtc())
                                        .eq(QuizQuestion::getId, id));
                        audit(actor.userId(), "QUIZ_QUESTION_RETIRED", id, "Retired quiz question");
                    }
                    return IdempotentResponse.of(
                            201, ApiResponse.success(responseOf(requireRow(id))));
                });
    }

    // -- 校验 ------------------------------------------------------------

    /** 解析逗号分隔的客观题 id（十进制、去重、最多 100 个）；空串返回空列表，格式非法直接 400。 */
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

    private static String trimmed(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim();
    }

    private void requireStaff(SessionPrincipal actor) {
        if ("STUDENT".equals(actor.role())) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
    }

    private QuizQuestion requireRow(long id) {
        var row = questions.selectById(id);
        if (row == null) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        return row;
    }

    // -- 校验 ------------------------------------------------------------

    private record Validated(
            String type, String stem, String optionsJson, String answerJson, String analysisJson,
            String tagsJson) {}

    @SuppressWarnings("unchecked")
    private Validated validate(Map<String, Object> request, QuizQuestion current) {
        Object typeValue = current != null ? current.getType() : request.get("type");
        if (!(typeValue instanceof String type) || !TYPES.contains(type)) {
            throw bad();
        }
        String stem = optionalText(request, current, "stem", 2000);
        if (stem == null || stem.isBlank()) {
            throw bad();
        }

        String optionsJson = null;
        Object answerNormalized = null;
        switch (type) {
            case "SINGLE_CHOICE", "MULTI_CHOICE" -> {
                List<String> options = options(request, current);
                if (options.size() < 2 || options.size() > 6) {
                    throw bad();
                }
                optionsJson = json.writeValueAsString(options);
                Object answer = value(request, current, "answer");
                if (type.equals("SINGLE_CHOICE")) {
                    if (!(answer instanceof String letter) || indexOfLetter(letter, options) < 0) {
                        throw bad();
                    }
                    answerNormalized = letter;
                } else {
                    if (!(answer instanceof List<?> letters) || letters.isEmpty() || letters.size() > 6) {
                        throw bad();
                    }
                    var normalized = new ArrayList<String>();
                    for (Object item : letters) {
                        if (!(item instanceof String letter) || indexOfLetter(letter, options) < 0) {
                            throw bad();
                        }
                        if (normalized.contains(letter)) {
                            throw bad();
                        }
                        normalized.add(letter);
                    }
                    normalized.sort(String::compareTo);
                    answerNormalized = normalized;
                }
            }
            case "TRUE_FALSE" -> {
                if (optionsPresent(request, current)) {
                    throw bad();
                }
                Object answer = value(request, current, "answer");
                if (!(answer instanceof Boolean bool)) {
                    throw bad();
                }
                answerNormalized = bool;
            }
            case "FILL_BLANK" -> {
                if (optionsPresent(request, current)) {
                    throw bad();
                }
                Object answer = value(request, current, "answer");
                if (!(answer instanceof List<?> alternatives)
                        || alternatives.isEmpty()
                        || alternatives.size() > 10) {
                    throw bad();
                }
                var normalized = new ArrayList<String>();
                for (Object item : alternatives) {
                    if (!(item instanceof String text)) {
                        throw bad();
                    }
                    String trimmed = text.trim();
                    if (trimmed.isEmpty() || trimmed.length() > 500) {
                        throw bad();
                    }
                    normalized.add(trimmed);
                }
                answerNormalized = normalized;
            }
            default -> throw bad();
        }

        String analysis = optionalText(request, current, "analysis", 1000);
        List<String> tags = tags(request, current);
        return new Validated(
                type,
                stem.trim(),
                optionsJson,
                json.writeValueAsString(answerNormalized),
                analysis == null || analysis.isBlank() ? null : analysis.trim(),
                json.writeValueAsString(tags));
    }

    private static int indexOfLetter(String letter, List<String> options) {
        if (letter == null || letter.length() != 1) {
            return -1;
        }
        int index = letter.charAt(0) - 'A';
        return index >= 0 && index < options.size() ? index : -1;
    }

    @SuppressWarnings("unchecked")
    private List<String> options(Map<String, Object> request, QuizQuestion current) {
        Object value =
                request.containsKey("options")
                        ? request.get("options")
                        : decode(current == null ? null : current.getOptions());
        if (!(value instanceof List<?> raw)) {
            throw bad();
        }
        var out = new ArrayList<String>();
        for (Object item : raw) {
            if (!(item instanceof String text)) {
                throw bad();
            }
            String trimmed = text.trim();
            if (trimmed.isEmpty() || trimmed.length() > 500) {
                throw bad();
            }
            out.add(trimmed);
        }
        return out;
    }

    private boolean optionsPresent(Map<String, Object> request, QuizQuestion current) {
        if (request.containsKey("options")) {
            return request.get("options") != null;
        }
        return current != null && current.getOptions() != null;
    }

    private Object value(Map<String, Object> request, QuizQuestion current, String field) {
        if (request.containsKey(field)) {
            return request.get(field);
        }
        return current == null ? null : decode(fieldJson(current, field));
    }

    private String fieldJson(QuizQuestion current, String field) {
        return switch (field) {
            case "answer" -> current.getAnswer();
            default -> null;
        };
    }

    private String optionalText(Map<String, Object> request, QuizQuestion current, String field, int max) {
        Object value;
        if (request.containsKey(field)) {
            value = request.get(field);
        } else {
            value = switch (field) {
                case "stem" -> current == null ? null : current.getStem();
                case "analysis" -> current == null ? null : current.getAnalysis();
                default -> null;
            };
        }
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text) || text.length() > max) {
            throw bad();
        }
        return text;
    }

    @SuppressWarnings("unchecked")
    private List<String> tags(Map<String, Object> request, QuizQuestion current) {
        Object value =
                request.containsKey("tags")
                        ? request.get("tags")
                        : decode(current == null ? "[]" : current.getTags());
        if (value == null) {
            value = List.of();
        }
        if (!(value instanceof List<?> raw) || raw.size() > 10) {
            throw bad();
        }
        var out = new ArrayList<String>();
        for (Object item : raw) {
            if (!(item instanceof String text) || text.isBlank() || text.length() > 30) {
                throw bad();
            }
            out.add(text.trim());
        }
        return out;
    }

    // -- 装配 ------------------------------------------------------------

    private Map<String, Object> responseOf(QuizQuestion row) {
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(row.getId()));
        out.put("type", row.getType());
        out.put("stem", row.getStem());
        out.put("options", decode(row.getOptions()));
        out.put("answer", decode(row.getAnswer()));
        out.put("analysis", row.getAnalysis());
        out.put("tags", decode(row.getTags()));
        out.put("status", row.getStatus());
        // 旧实现直接 String.valueOf(JDBC Timestamp)：带空格分隔的本地格式，保持逐字一致。
        out.put("createdAt", String.valueOf(Timestamp.valueOf(row.getCreatedAt())));
        out.put("updatedAt", String.valueOf(Timestamp.valueOf(row.getUpdatedAt())));
        return out;
    }

    private void audit(long actorUserId, String action, long id, String summary) {
        var row = new AssessmentAudit();
        row.setActorUserId(actorUserId);
        row.setAction(action);
        row.setResourceType("QUIZ_QUESTION");
        row.setResourceId(id);
        row.setSummary(summary);
        row.setResult("SUCCESS");
        row.setOccurredAt(nowUtc());
        audits.insert(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private Object decode(String raw) {
        if (raw == null || "null".equals(raw)) {
            return null;
        }
        return json.readValue(raw, Object.class);
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }
}
