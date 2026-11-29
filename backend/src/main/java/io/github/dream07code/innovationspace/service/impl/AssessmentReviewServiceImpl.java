package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.validation.RequestFields;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.entity.AssessmentAudit;
import io.github.dream07code.innovationspace.entity.AssessmentReviewEntity;
import io.github.dream07code.innovationspace.entity.AssessmentSubmission;
import io.github.dream07code.innovationspace.mapper.AssessmentAuditMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentReviewEntityMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentEvaluationService;
import io.github.dream07code.innovationspace.service.AssessmentReviewService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * OJ 编程题人工评阅实现。
 *
 * <p>版本链：每次评阅占一个递增 version（与提交版本解耦），同一条提交只有 ACTIVE 评阅；
 * 重放由 Idempotency-Key 承担，结果明细刷新在幂等事务提交后执行。
 */
@Service
public class AssessmentReviewServiceImpl implements AssessmentReviewService {

    private final AssessmentReviewEntityMapper reviews;
    private final AssessmentSubmissionMapper submissions;
    private final AssessmentMapper assessments;
    private final AssessmentAuditMapper audits;
    private final IdempotencyService idem;
    private final AssessmentEvaluationService evaluations;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();

    public AssessmentReviewServiceImpl(
            AssessmentReviewEntityMapper reviews,
            AssessmentSubmissionMapper submissions,
            AssessmentMapper assessments,
            AssessmentAuditMapper audits,
            IdempotencyService idem,
            AssessmentEvaluationService evaluations,
            Clock clock) {
        this.reviews = reviews;
        this.submissions = submissions;
        this.assessments = assessments;
        this.audits = audits;
        this.idem = idem;
        this.evaluations = evaluations;
        this.clock = clock;
    }

    @Override
    public IdempotentResponse<Map<String, Object>> create(
            long submissionId, Map<String, Object> request, SessionPrincipal actor, String key) {
        requireReviewer(actor);
        validate(request);
        long submissionVersion = integer(request.get("submissionVersion"));
        long reviewVersion = integer(request.get("reviewVersion"));
        int score = Math.toIntExact(integer(request.get("score")));
        String comment = (String) request.get("comment");
        requireVisible(submissionId, actor);
        var result =
                idem.execute(
                        actor,
                        "POST",
                        "/api/v1/assessment-submissions/" + submissionId + "/reviews",
                        key,
                        request,
                        () -> {
                            var submission =
                                    submissions.selectOne(
                                            Wrappers.<AssessmentSubmission>lambdaQuery()
                                                    .eq(AssessmentSubmission::getId, submissionId)
                                                    .last("FOR UPDATE"));
                            if (submission == null) {
                                throw notFound();
                            }
                            long currentVersion = submission.getVersion();
                            if (currentVersion != submissionVersion) {
                                throw versionConflict();
                            }
                            int next = reviews.selectNextVersion(submissionId);
                            if (next != reviewVersion) {
                                throw versionConflict();
                            }
                            reviews.update(
                                    null,
                                    Wrappers.<AssessmentReviewEntity>lambdaUpdate()
                                            .set(AssessmentReviewEntity::getStatus, "SUPERSEDED")
                                            .set(AssessmentReviewEntity::getUpdatedAt, nowUtc())
                                            .eq(AssessmentReviewEntity::getSubmissionId, submissionId)
                                            .eq(AssessmentReviewEntity::getStatus, "ACTIVE"));
                            reviews.insertReview(
                                    submissionId,
                                    submission.getMemberId(),
                                    actor.userId(),
                                    score,
                                    comment,
                                    reviewVersion,
                                    nowUtc());
                            audit(
                                    actor.userId(),
                                    "ASSESSMENT_REVIEWED",
                                    submissionId,
                                    "{\"reviewVersion\":" + reviewVersion + ",\"score\":" + score + "}",
                                    "Assessment reviewed");
                            return IdempotentResponse.of(
                                    201, ApiResponse.success(response(submissionId, reviewVersion)));
                        });
        // 结果明细刷新在幂等事务提交后执行（与旧实现一致，重放时也会执行）。
        evaluations.refreshResult(submissionId);
        return result;
    }

    @Override
    public PageResult<Map<String, Object>> list(
            long submissionId, SessionPrincipal actor, int page, int size) {
        requireReviewer(actor);
        requireVisible(submissionId, actor);
        if (page < 1 || size < 1 || size > 200) {
            throw bad();
        }
        var result = reviews.selectReviewPage(Page.of(page, size), submissionId);
        var items = new ArrayList<Map<String, Object>>();
        for (var row : result.getRecords()) {
            items.add(reviewOut(row));
        }
        return PageResult.of(items, page, size, result.getTotal());
    }

    private Map<String, Object> response(long submissionId, long version) {
        var row = reviews.selectReviewRow(submissionId, version);
        if (row == null) {
            throw notFound();
        }
        return reviewOut(row);
    }

    private Map<String, Object> reviewOut(AssessmentReviewEntityMapper.ReviewRow row) {
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(row.id()));
        out.put("submissionId", String.valueOf(row.submissionId()));
        out.put("memberId", String.valueOf(row.memberId()));
        out.put("memberName", row.memberName());
        out.put("memberStudentNo", row.memberStudentNo());
        out.put("reviewerId", String.valueOf(row.reviewerId()));
        out.put("reviewerName", row.reviewerName());
        out.put("score", row.score());
        out.put("comment", row.comment());
        out.put("status", row.status());
        out.put("version", row.version());
        out.put("createdAt", time(row.createdAt()));
        out.put("updatedAt", time(row.updatedAt()));
        return out;
    }

    private void requireVisible(long submissionId, SessionPrincipal actor) {
        var submission = submissions.selectById(submissionId);
        if (submission == null) {
            throw notFound();
        }
        var assessment = assessments.selectById(submission.getAssessmentId());
        if (assessment == null) {
            throw notFound();
        }
        long directionId = assessment.getDirectionId();
        if ("COLLEGE_ADMIN".equals(actor.role())) {
            return;
        }
        if ("DIRECTION_LEADER".equals(actor.role())
                && actor.managedDirectionIds().contains(directionId)) {
            return;
        }
        throw notFound();
    }

    private static void requireReviewer(SessionPrincipal actor) {
        if (!"COLLEGE_ADMIN".equals(actor.role()) && !"DIRECTION_LEADER".equals(actor.role())) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
    }

    private static void validate(Map<String, Object> request) {
        if (request == null) {
            throw bad();
        }
        // 多带字段、缺字段、数值越界都要点名到字段：只说「内容不合法」时排查不动。
        RequestFields.rejectUnknown(
                request, Set.of("submissionVersion", "reviewVersion", "score", "comment"));
        RequestFields.requirePresent(request, "submissionVersion", "reviewVersion", "score", "comment");
        RequestFields.integerInRange(
                request.get("submissionVersion"), "submissionVersion", 1, Integer.MAX_VALUE);
        // reviewVersion 从 1 开始、上限一百万：传 0 时提示里直接写出合法区间。
        RequestFields.integerInRange(request.get("reviewVersion"), "reviewVersion", 1, 1_000_000);
        RequestFields.integerInRange(request.get("score"), "score", 0, 100);
        if (!(request.get("comment") instanceof String comment)
                || comment.isBlank()
                || comment.length() > 2000) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, "comment must be 1-2000 characters");
        }
    }

    private static long integer(Object value) {
        if (!(value instanceof Number number)
                || number.longValue() != number.intValue()
                || number.longValue() < 0) {
            throw bad();
        }
        return number.longValue();
    }

    private void audit(long actorUserId, String action, long resourceId, String detail, String summary) {
        var row = new AssessmentAudit();
        row.setActorUserId(actorUserId);
        row.setAction(action);
        row.setResourceType("SUBMISSION");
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

    private static ApiException notFound() {
        return new ApiException(404, ErrorCode.NOT_FOUND);
    }

    private static ApiException versionConflict() {
        return new ApiException(409, ErrorCode.VERSION_CONFLICT);
    }
}
