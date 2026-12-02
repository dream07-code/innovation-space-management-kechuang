package io.github.dream07code.innovationspace.service.impl;

import static io.github.dream07code.innovationspace.service.support.DashboardQuerySupport.BUSINESS_ZONE;

import io.github.dream07code.innovationspace.ai.scoring.ScoringRubric;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.Jsons;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.config.properties.LocalReportImageProperties;
import io.github.dream07code.innovationspace.config.properties.PointsPolicyProperties;
import io.github.dream07code.innovationspace.config.properties.ReportImageStorageProperties;
import io.github.dream07code.innovationspace.config.properties.ReportProperties;
import io.github.dream07code.innovationspace.entity.AuditLog;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.entity.Report;
import io.github.dream07code.innovationspace.entity.ReportScoringTask;
import io.github.dream07code.innovationspace.entity.ReportVersion;
import io.github.dream07code.innovationspace.enums.ReportStatus;
import io.github.dream07code.innovationspace.enums.ReportType;
import io.github.dream07code.innovationspace.mapper.AuditLogMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.ReportMapper;
import io.github.dream07code.innovationspace.mapper.ReportScoringTaskMapper;
import io.github.dream07code.innovationspace.mapper.ReportVersionMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.innovationspace.service.ReportService;
import io.github.dream07code.innovationspace.service.support.ReportImagePolicy;
import io.github.dream07code.innovationspace.service.support.ReportPeriodPolicy;
import io.github.dream07code.innovationspace.service.support.ReportScopePolicy;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 日报/周报实现。报告内容是 JSON 文档（content_json），响应里扁平合并到顶层——
 * 这是文档型数据，不像普通 CRUD 那样适合 record VO；接口签名保持 Map 是有意的偏离。
 *
 * <p>提交/更新的积分结算走 {@link PointLedgerService#appendIfAbsent}（幂等键唯一）；
 * AI 评分走 report_scoring_task 队列，由 ScoringWorker 异步消费。
 */
@Service
public class ReportServiceImpl implements ReportService {

    private static final java.time.format.DateTimeFormatter OFFSET_FORMAT =
            java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final ReportMapper reports;
    private final ReportVersionMapper versions;
    private final ReportScoringTaskMapper scoringTasks;
    private final MemberMapper members;
    private final AuditLogMapper auditLogs;
    private final IdempotencyService idempotency;
    private final ReportProperties props;
    private final PointsPolicyProperties pointsPolicy;
    private final PointLedgerService points;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final ReportPeriodPolicy periods;
    private final ReportImagePolicy imagePolicy;
    private final JsonMapper json = JsonMapper.builder().build();

    public ReportServiceImpl(
            ReportMapper reports,
            ReportVersionMapper versions,
            ReportScoringTaskMapper scoringTasks,
            MemberMapper members,
            AuditLogMapper auditLogs,
            IdempotencyService idempotency,
            ReportProperties props,
            PointsPolicyProperties pointsPolicy,
            PointLedgerService points,
            Clock clock,
            PlatformTransactionManager manager,
            ReportImageStorageProperties storageProps,
            LocalReportImageProperties localStorageProps) {
        this.reports = reports;
        this.versions = versions;
        this.scoringTasks = scoringTasks;
        this.members = members;
        this.auditLogs = auditLogs;
        this.idempotency = idempotency;
        this.props = props;
        this.pointsPolicy = pointsPolicy;
        this.points = points;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
        this.periods = new ReportPeriodPolicy(clock);
        this.imagePolicy = new ReportImagePolicy(allowedImagePrefixes(storageProps, localStorageProps));
    }

    private static List<String> allowedImagePrefixes(
            ReportImageStorageProperties storageProps, LocalReportImageProperties localProps) {
        var prefixes = new ArrayList<String>();
        if (localProps.enabled()) prefixes.add(localProps.getPublicPrefix());
        if (!storageProps.getDomain().isBlank()) prefixes.add(storageProps.getDomain());
        return prefixes;
    }

    // ---- 建草稿 ----

    @Override
    public IdempotentResponse<Map<String, Object>> create(
            ReportType type, Map<String, Object> request, SessionPrincipal principal, String key) {
        if (principal.memberId() == null) throw new ApiException(403, ErrorCode.FORBIDDEN);
        ReportScopePolicy.requireOwner(principal, principal.memberId());
        Map<String, Object> content = normalizeContent(request, type, true);
        if (type == ReportType.DAILY
                && (!(content.get("learningContent") instanceof String learning) || learning.isBlank())) {
            throw bad();
        }
        LocalDate day = periods.dailyPeriod();
        ReportPeriodPolicy.WeekPeriod week = periods.weeklyPeriod();
        if (type == ReportType.DAILY
                && request.get("reportDate") != null && !day.toString().equals(request.get("reportDate"))) {
            throw bad();
        }
        if (type == ReportType.WEEKLY && !week.start().toString().equals(request.get("weekStart"))) {
            throw bad();
        }
        String path = "/api/v1/" + (type == ReportType.DAILY ? "daily-reports" : "weekly-reports");
        return idempotency.execute(principal, "POST", path, key, request, () ->
                tx.execute(status -> {
                    Member member = members.selectById(principal.memberId());
                    if (member == null || !"ACTIVE".equals(member.getMembershipStatus())) {
                        throw new ApiException(409, ErrorCode.INVALID_STATE);
                    }
                    Long direction = member.getDirectionId();
                    // 同一周期只能有一篇：唯一索引兜底，这里先查一次给用户明确错误。
                    // 注意：条件值必须先用三元算好——eq() 的 boolean 只控制是否拼接 SQL，
                    // 参数本身是无条件求值的，直接写 LocalDate.parse(reportDate) 会在另一分支上收到 null。
                    Long duplicate = reports.selectCount(com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaQuery()
                            .eq(Report::getMemberId, principal.memberId())
                            .eq(Report::getReportType, type.name())
                            .eq(type == ReportType.DAILY, Report::getReportDate, day)
                            .eq(type == ReportType.WEEKLY, Report::getWeekStart, week.start()));
                    if (duplicate != null && duplicate > 0) {
                        throw new ApiException(409, ErrorCode.REPORT_ALREADY_EXISTS);
                    }
                    LocalDateTime now = nowUtc();
                    Report row = new Report();
                    row.setMemberId(principal.memberId());
                    row.setDirectionId(direction);
                    row.setReportType(type.name());
                    row.setReportDate(type == ReportType.DAILY ? day : null);
                    row.setWeekStart(type == ReportType.WEEKLY ? week.start() : null);
                    row.setWeekEnd(type == ReportType.WEEKLY ? week.end() : null);
                    row.setStatus("DRAFT");
                    row.setCurrentVersion(1L);
                    row.setScoreStatus("NOT_REQUESTED");
                    row.setCreatedAt(now);
                    row.setUpdatedAt(now);
                    reports.insert(row);
                    insertVersion(row.getId(), 1, principal.userId(), content, now);
                    return new IdempotentResponse<>(201, ApiResponse.success(response(row.getId())));
                }));
    }

    // ---- 提交 ----

    @Override
    public IdempotentResponse<Map<String, Object>> submit(
            long id, long version, SessionPrincipal principal, String key) {
        return idempotency.execute(principal, "POST",
                "/api/v1/" + reportPath(id) + "/" + id + "/submit", key,
                Map.of("version", version), () ->
                tx.execute(status -> {
                    lockMemberForReport(id);
                    Report row = locked(id, true);
                    ReportScopePolicy.requireOwner(principal, row.getMemberId());
                    if (row.getCurrentVersion() != version) {
                        throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
                    }
                    if ("SUBMITTED".equals(row.getStatus())) {
                        return new IdempotentResponse<>(200, ApiResponse.success(response(id)));
                    }
                    requireCurrentPeriod(id, row);
                    ReportType type = ReportType.valueOf(row.getReportType());
                    Map<String, Object> content = content(id, version);
                    if (!ReportScopePolicy.validContent(type, content, true)) throw bad();
                    requireReadyRules();
                    Long versionId = reports.selectVersionId(id, version);
                    LocalDateTime now = nowUtc();
                    Instant editableUntil = periodEnd(type, row).atZone(BUSINESS_ZONE).toInstant();
                    reports.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaUpdate()
                            .eq(Report::getId, id)
                            .set(Report::getStatus, "SUBMITTED")
                            .set(Report::getFirstSubmittedAt, now)
                            .set(Report::getEditableUntil, LocalDateTime.ofInstant(editableUntil, ZoneOffset.UTC))
                            .set(Report::getScoreStatus, "QUEUED")
                            .set(Report::getRubricVersion, ScoringRubric.VERSION)
                            .set(Report::getUpdatedAt, now));
                    int base = type == ReportType.DAILY ? props.getDailyBasePoints() : props.getWeeklyBasePoints();
                    points.appendIfAbsent(
                            row.getMemberId(), id, versionId, base, "SUBMISSION_BASE",
                            "REPORT_SUBMISSION:" + id + ":" + version, clock.instant());
                    insertTask(id, versionId, now);
                    return new IdempotentResponse<>(200, ApiResponse.success(response(id)));
                }));
    }

    // ---- 合并修改 ----

    @Override
    public Map<String, Object> update(
            long id, Map<String, Object> request, SessionPrincipal principal, ReportType type) {
        return tx.execute(status -> {
            lockMemberForReport(id);
            Report row = locked(id, true);
            ReportScopePolicy.requireOwner(principal, row.getMemberId());
            ReportType actual = ReportType.valueOf(row.getReportType());
            if (actual != type) throw ApiException.notFound();
            Object rawVersion = request.get("version");
            if (!(rawVersion instanceof Number number) || number.longValue() < 1) throw bad();
            if (request.size() < 2) throw bad();
            long version = number.longValue();
            if (row.getCurrentVersion() != version) {
                throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
            }
            ReportStatus reportStatus = ReportStatus.valueOf(row.getStatus());
            if ("MANUAL".equals(row.getScoreStatus())) throw new ApiException(409, ErrorCode.INVALID_STATE);
            if (reportStatus == ReportStatus.DRAFT) requireCurrentPeriod(id, row);
            LocalDateTime editableUntil = row.getEditableUntil();
            if (!periods.isEditable(reportStatus,
                    editableUntil == null ? null : editableUntil.toInstant(ZoneOffset.UTC), clock.instant())) {
                throw new ApiException(409, ErrorCode.INVALID_STATE);
            }
            Map<String, Object> patch = new LinkedHashMap<>(request);
            patch.remove("version");
            if (patch.containsKey("reportDate") || patch.containsKey("weekStart") || patch.containsKey("weekEnd")) throw bad();
            Map<String, Object> merged = new LinkedHashMap<>(content(id, version));
            merged.putAll(normalizeContent(patch, type, false));
            normalizeMerged(merged, type);
            if (reportStatus == ReportStatus.SUBMITTED && !ReportScopePolicy.validContent(type, merged, true)) throw bad();
            long newVersion = version + 1;
            LocalDateTime now = nowUtc();
            versions.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<ReportVersion>lambdaUpdate()
                    .eq(ReportVersion::getReportId, id)
                    .eq(ReportVersion::getVersion, version)
                    .eq(ReportVersion::getIsCurrent, true)
                    .set(ReportVersion::getIsCurrent, false));
            insertVersion(id, newVersion, principal.userId(), merged, now);
            if (reportStatus == ReportStatus.SUBMITTED) {
                reports.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaUpdate()
                        .eq(Report::getId, id)
                        .set(Report::getCurrentVersion, newVersion)
                        .set(Report::getScoreStatus, "QUEUED")
                        .set(Report::getFinalScore, null)
                        .set(Report::getScoreReason, null)
                        .set(Report::getRubricVersion, ScoringRubric.VERSION)
                        .set(Report::getUpdatedAt, now));
                Long versionId = reports.selectVersionId(id, newVersion);
                insertTask(id, versionId, now);
            } else {
                reports.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaUpdate()
                        .eq(Report::getId, id)
                        .set(Report::getCurrentVersion, newVersion)
                        .set(Report::getUpdatedAt, now));
            }
            return response(id);
        });
    }

    // ---- 人工评分 ----

    @Override
    public Map<String, Object> manualScore(
            long id, Map<String, Object> request, SessionPrincipal principal, ReportType type) {
        int score = manualScoreValue(request.get("score"));
        String reason = manualReason(request.get("reason"));
        if (!Set.of("score", "reason").containsAll(request.keySet())) throw bad();
        return tx.execute(status -> {
            lockMemberRow(id);
            Report row = locked(id, true);
            if (ReportType.valueOf(row.getReportType()) != type) throw ApiException.notFound();
            requireManualScoreScope(principal, row);
            if (!"SUBMITTED".equals(row.getStatus())) throw new ApiException(409, ErrorCode.INVALID_STATE);
            long memberId = row.getMemberId();
            long version = row.getCurrentVersion();
            Long versionId = reports.selectVersionId(id, version);
            int currentPoints = reports.sumDeltaByReport(id);
            int target = manualTarget(type, score);
            int delta = target - currentPoints;
            Instant now = clock.instant();
            if (delta != 0) {
                points.appendIfAbsent(memberId, id, versionId, delta, "MANUAL_ADJUSTMENT",
                        "MANUAL_SCORE:" + id + ":" + version + ":" + score + ":" + now.toEpochMilli(), now);
            }
            reports.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaUpdate()
                    .eq(Report::getId, id)
                    .set(Report::getScoreStatus, "MANUAL")
                    .set(Report::getFinalScore, score)
                    .set(Report::getScoreReason, reason)
                    .set(Report::getUpdatedAt, nowUtc()));
            scoringTasks.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<ReportScoringTask>lambdaUpdate()
                    .eq(ReportScoringTask::getReportId, id)
                    .in(ReportScoringTask::getStatus, "QUEUED", "RETRYING", "PROCESSING")
                    .set(ReportScoringTask::getStatus, "STALE")
                    .set(ReportScoringTask::getFinishedAt, nowUtc())
                    .set(ReportScoringTask::getUpdatedAt, nowUtc()));
            AuditLog auditRow = new AuditLog();
            auditRow.setActorUserId(principal.userId());
            auditRow.setAction("REPORT_MANUAL_SCORE");
            auditRow.setResourceType("REPORT");
            auditRow.setResourceId(id);
            auditRow.setReason(reason);
            auditRow.setSummary("人工评分 " + score + " 分");
            auditRow.setResult("SUCCESS");
            auditRow.setOccurredAt(nowUtc());
            auditLogs.insert(auditRow);
            return response(id);
        });
    }

    // ---- 查询 ----

    @Override
    public Map<String, Object> get(long id, SessionPrincipal principal) {
        Report row = reports.selectById(id);
        if (row == null) throw ApiException.notFound();
        requireVisible(principal, row);
        return response(id);
    }

    @Override
    public PageResult<Map<String, Object>> list(
            ReportType type, SessionPrincipal principal, int page, int size,
            Long memberId, Long directionId, String fromDate, String toDate, String status, String scoreStatus) {
        validatePage(page, size);
        LocalDate from = parseDate(fromDate);
        LocalDate to = parseDate(toDate);
        if (from != null && to != null && from.isAfter(to)) throw bad();
        if (status != null && !status.equals("DRAFT") && !status.equals("SUBMITTED")) throw bad();
        if (scoreStatus != null && !validScoreStatus(scoreStatus)) throw bad();
        if ("COLLEGE_ADMIN".equals(principal.role()) && "DRAFT".equals(status)) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
        Long scopeMemberId = "STUDENT".equals(principal.role()) || principal.managedDirectionIds().isEmpty()
                ? principal.memberId() : null;
        List<Long> scopes = "DIRECTION_LEADER".equals(principal.role())
                ? principal.managedDirectionIds() : List.of();
        if (memberId != null) {
            requireRequestedMember(principal, memberId);
        }
        if (directionId != null) {
            requireRequestedDirection(principal, directionId);
        }
        boolean admin = "COLLEGE_ADMIN".equals(principal.role());
        boolean leader = "DIRECTION_LEADER".equals(principal.role());
        var result = reports.selectReportPage(
                com.baomidou.mybatisplus.extension.plugins.pagination.Page.of(page, size),
                type.name(), admin, leader, scopeMemberId, scopes, memberId, directionId,
                from, to,
                status == null || status.isBlank() ? null : status,
                scoreStatus == null || scoreStatus.isBlank() ? null : scoreStatus);
        var items = new ArrayList<Map<String, Object>>();
        // 一页报告的积分合计与版本内容批量取回，主体与成员姓名已在分页行内，消除列表 N+1。
        var ids = new ArrayList<Long>();
        for (var row : result.getRecords()) {
            ids.add(row.id());
        }
        var deltaSums = new java.util.HashMap<Long, Integer>();
        if (!ids.isEmpty()) {
            for (var delta : reports.selectDeltaSums(ids)) {
                deltaSums.put(delta.reportId(), delta.total());
            }
        }
        var contents = new java.util.HashMap<Long, Map<String, Object>>();
        if (!ids.isEmpty()) {
            for (var contentRow : reports.selectContents(result.getRecords())) {
                contents.put(contentRow.reportId(), parseContent(contentRow.contentJson()));
            }
        }
        for (var row : result.getRecords()) {
            items.add(
                    listResponse(
                            row,
                            deltaSums.getOrDefault(row.id(), 0),
                            contents.get(row.id())));
        }
        return PageResult.of(items, page, size, result.getTotal());
    }

    /** 列表行响应：与详情 buildResponse 同键序同口径，但不再逐行回查成员/积分/版本。 */
    private Map<String, Object> listResponse(
            ReportMapper.ReportListRow row, int deltaSum, Map<String, Object> content) {
        ReportType type = ReportType.valueOf(row.reportType());
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(row.id()));
        out.put("memberId", String.valueOf(row.memberId()));
        out.put("memberName", row.memberName());
        out.put("memberStudentNo", row.memberStudentNo());
        out.put("directionId", String.valueOf(row.directionId()));
        out.put("status", row.status());
        out.put("version", row.currentVersion());
        out.put("scoreStatus", row.scoreStatus());
        out.put("awardedPoints", deltaSum);
        out.put("finalScore", row.finalScore());
        out.put("scoreReason", row.scoreReason());
        out.put("firstSubmittedAt", TimeFormat.toOffset(row.firstSubmittedAt()));
        out.put("updatedAt", TimeFormat.toOffset(row.updatedAt()));
        Instant editableUntil = row.editableUntil() == null
                ? periodEnd(type, row).atZone(BUSINESS_ZONE).toInstant()
                : row.editableUntil().toInstant(ZoneOffset.UTC);
        out.put("editable", periods.isEditable(
                ReportStatus.valueOf(row.status()), editableUntil, clock.instant()));
        out.put("editableUntil", OFFSET_FORMAT.format(editableUntil.atZone(BUSINESS_ZONE)));
        out.put("ruleVersion", row.rubricVersion());
        if (type == ReportType.DAILY) {
            out.put("reportDate", dateStr(row.reportDate()));
        } else {
            out.put("weekStart", dateStr(row.weekStart()));
            out.put("weekEnd", dateStr(row.weekEnd()));
        }
        out.putAll(content == null ? Map.<String, Object>of() : content);
        return out;
    }

    /** 版本内容 JSON 解析（与单条详情共用口径：坏数据直接 500，不静默丢弃）。 */
    private Map<String, Object> parseContent(String contentJson) {
        if (contentJson == null) {
            return Map.of();
        }
        try {
            return Jsons.fromJson(
                    contentJson, new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception error) {
            throw new IllegalStateException("Stored report content is invalid");
        }
    }

    // ---- 响应组装 ----

    /** 详情响应：固定字段 + content_json 扁平合并 + 成员姓名/学号 + 积分合计。 */
    private Map<String, Object> response(long id) {
        Report row = reports.selectById(id);
        if (row == null) throw ApiException.notFound();
        return buildResponse(row);
    }

    private Map<String, Object> buildResponse(Report row) {
        long version = row.getCurrentVersion();
        ReportType type = ReportType.valueOf(row.getReportType());
        var out = new LinkedHashMap<String, Object>();
        out.put("id", String.valueOf(row.getId()));
        out.put("memberId", String.valueOf(row.getMemberId()));
        io.github.dream07code.innovationspace.entity.Member member = members.selectById(row.getMemberId());
        out.put("memberName", member == null ? null : member.getName());
        out.put("memberStudentNo", member == null ? null : member.getStudentNo());
        out.put("directionId", String.valueOf(row.getDirectionId()));
        out.put("status", row.getStatus());
        out.put("version", version);
        out.put("scoreStatus", row.getScoreStatus());
        out.put("awardedPoints", reports.sumDeltaByReport(row.getId()));
        out.put("finalScore", row.getFinalScore());
        out.put("scoreReason", row.getScoreReason());
        out.put("firstSubmittedAt", TimeFormat.toOffset(row.getFirstSubmittedAt()));
        out.put("updatedAt", TimeFormat.toOffset(row.getUpdatedAt()));
        Instant editableUntil = row.getEditableUntil() == null
                ? periodEnd(type, row).atZone(BUSINESS_ZONE).toInstant()
                : row.getEditableUntil().toInstant(ZoneOffset.UTC);
        out.put("editable", periods.isEditable(
                ReportStatus.valueOf(row.getStatus()), editableUntil, clock.instant()));
        out.put("editableUntil", OFFSET_FORMAT.format(editableUntil.atZone(BUSINESS_ZONE)));
        out.put("ruleVersion", row.getRubricVersion());
        if (type == ReportType.DAILY) {
            out.put("reportDate", dateStr(row.getReportDate()));
        } else {
            out.put("weekStart", dateStr(row.getWeekStart()));
            out.put("weekEnd", dateStr(row.getWeekEnd()));
        }
        out.putAll(content(row.getId(), version));
        return out;
    }

    // ---- 内部方法 ----

    private Map<String, Object> content(long id, long version) {
        ReportVersion versionRow = versions.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers.<ReportVersion>lambdaQuery()
                .eq(ReportVersion::getReportId, id)
                .eq(ReportVersion::getVersion, version));
        if (versionRow == null) return Map.of();
        try {
            return Jsons.fromJson(versionRow.getContentJson(),
                    new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception error) {
            throw new IllegalStateException("Stored report content is invalid");
        }
    }

    private void insertVersion(long id, long version, long user, Map<String, Object> content, LocalDateTime now) {
        String text = json.writeValueAsString(content);
        ReportVersion row = new ReportVersion();
        row.setReportId(id);
        row.setVersion(version);
        row.setContentJson(text);
        row.setContentHash(contentHash(text));
        row.setEditedBy(user);
        row.setCreatedAt(now);
        row.setIsCurrent(true);
        versions.insert(row);
    }

    private byte[] contentHash(String text) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return digest.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private void insertTask(long reportId, long versionId, LocalDateTime now) {
        ReportScoringTask task = new ReportScoringTask();
        task.setReportId(reportId);
        task.setReportVersionId(versionId);
        task.setStatus("QUEUED");
        task.setAttempt(0);
        task.setRubricVersion(ScoringRubric.VERSION);
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        scoringTasks.insert(task);
    }

    private void lockMemberForReport(long reportId) {
        Report row = reports.selectById(reportId);
        if (row == null) throw ApiException.notFound();
        io.github.dream07code.innovationspace.entity.Member member = members.selectOne(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<Member>lambdaQuery()
                        .eq(Member::getId, row.getMemberId())
                        .eq(Member::getMembershipStatus, "ACTIVE")
                        .last("FOR UPDATE"));
        if (member == null) throw new ApiException(409, ErrorCode.INVALID_STATE);
    }

    private void lockMemberRow(long reportId) {
        Report row = reports.selectById(reportId);
        if (row == null) throw ApiException.notFound();
        members.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers.<Member>lambdaQuery()
                .eq(Member::getId, row.getMemberId())
                .last("FOR UPDATE"));
    }

    private void requireManualScoreScope(SessionPrincipal principal, Report row) {
        if ("COLLEGE_ADMIN".equals(principal.role())) return;
        long memberId = row.getMemberId();
        long directionId = row.getDirectionId();
        if ("DIRECTION_LEADER".equals(principal.role())
                && (principal.memberId() == null || principal.memberId() != memberId)
                && principal.managedDirectionIds().contains(directionId)) return;
        throw new ApiException(403, ErrorCode.FORBIDDEN);
    }

    private static int manualScoreValue(Object value) {
        if (!(value instanceof Number number)) throw bad();
        int score = number.intValue();
        if (number.doubleValue() != score || score < 1 || score > 3) throw bad();
        return score;
    }

    private static String manualReason(Object value) {
        if (value == null) return null;
        if (!(value instanceof String text) || text.length() > 1000) throw bad();
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private int manualTarget(ReportType type, int score) {
        if (!"BASE_PLUS_AI".equals(pointsPolicy.getPointsMode())) return score;
        int base = type == ReportType.DAILY ? props.getDailyBasePoints() : props.getWeeklyBasePoints();
        return base + score;
    }

    private Report locked(long id, boolean lock) {
        Report row = lock
                ? reports.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaQuery().eq(Report::getId, id).last("FOR UPDATE"))
                : reports.selectById(id);
        if (row == null) throw ApiException.notFound();
        return row;
    }

    private void requireVisible(SessionPrincipal principal, Report row) {
        if (!ReportScopePolicy.canAccess(principal, row.getMemberId(), row.getDirectionId(),
                "DRAFT".equals(row.getStatus()))) {
            throw ApiException.notFound();
        }
    }

    private void requireRequestedMember(SessionPrincipal principal, long memberId) {
        if ("COLLEGE_ADMIN".equals(principal.role())) return;
        if (principal.memberId() != null && principal.memberId() == memberId) return;
        if ("DIRECTION_LEADER".equals(principal.role())) {
            if (principal.managedDirectionIds().isEmpty()) throw new ApiException(403, ErrorCode.FORBIDDEN);
            // 成员在所辖方向，或历史报告在所辖方向：负责人都能看。
            io.github.dream07code.innovationspace.entity.Member m = members.selectById(memberId);
            if (m != null && principal.managedDirectionIds().contains(m.getDirectionId())) return;
            if (reports.selectCount(com.baomidou.mybatisplus.core.toolkit.Wrappers.<Report>lambdaQuery()
                    .eq(Report::getMemberId, memberId)
                    .in(Report::getDirectionId, principal.managedDirectionIds())) > 0) return;
        }
        throw new ApiException(403, ErrorCode.FORBIDDEN);
    }

    private void requireRequestedDirection(SessionPrincipal principal, long directionId) {
        if ("COLLEGE_ADMIN".equals(principal.role())) return;
        if (principal.memberId() != null) {
            io.github.dream07code.innovationspace.entity.Member m = members.selectById(principal.memberId());
            if (m != null && m.getDirectionId() == directionId) return;
        }
        if ("DIRECTION_LEADER".equals(principal.role())
                && principal.managedDirectionIds().contains(directionId)) return;
        throw new ApiException(403, ErrorCode.FORBIDDEN);
    }

    private void requireReadyRules() {
        pointsPolicy.validate();
        if (!"READY".equals(props.getPointsPolicyStatus())
                || (props.getDailyBasePoints() < 1 || props.getDailyBasePoints() > 3)
                || (props.getWeeklyBasePoints() < 1 || props.getWeeklyBasePoints() > 3)) {
            throw new ApiException(503, ErrorCode.RULES_NOT_CONFIGURED);
        }
    }

    private void requireCurrentPeriod(long id, Report row) {
        ReportType type = ReportType.valueOf(row.getReportType());
        LocalDate current = periods.dailyPeriod();
        boolean currentPeriod = type == ReportType.DAILY
                ? current.toString().equals(dateStr(row.getReportDate()))
                : periods.weeklyPeriod().start().toString().equals(dateStr(row.getWeekStart()));
        if (!currentPeriod) throw new ApiException(409, ErrorCode.INVALID_STATE);
    }

    private String reportPath(long id) {
        // 幂等键的路径里要带报告类型，所以先查一次；查不到就是 404，
        // 不能直接链式 .getReportType()（对不存在的 id 会 NPE → 500）。
        Report row = reports.selectById(id);
        if (row == null) throw ApiException.notFound();
        return ReportType.valueOf(row.getReportType()) == ReportType.DAILY
                ? "daily-reports" : "weekly-reports";
    }

    private Map<String, Object> normalizeContent(
            Map<String, Object> request, ReportType type, boolean create) {
        Set<String> allowed = type == ReportType.DAILY
                ? Set.of("reportDate", "learningContent", "gains", "problems", "nextPlan", "links", "images")
                : Set.of("weekStart", "summary", "achievements", "reflections", "nextWeekPlan", "links", "images");
        if (!allowed.containsAll(request.keySet())) throw bad();
        Map<String, Object> content = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : request.entrySet()) {
            String key = entry.getKey();
            if (key.equals("reportDate") || key.equals("weekStart") || key.equals("weekEnd")) continue;
            Object value = entry.getValue();
            if ("links".equals(key)) content.put(key, links(value));
            else if ("images".equals(key)) content.put(key, imagePolicy.normalize(value, type));
            else content.put(key, text(value, limit(type, key)));
        }
        if (create) {
            if (type == ReportType.DAILY) {
                content.putIfAbsent("learningContent", "");
                content.putIfAbsent("gains", "");
                content.putIfAbsent("problems", null);
                content.putIfAbsent("nextPlan", null);
            } else {
                content.putIfAbsent("summary", "");
                content.putIfAbsent("achievements", "");
                content.putIfAbsent("reflections", null);
                content.putIfAbsent("nextWeekPlan", null);
            }
            content.putIfAbsent("links", new ArrayList<>());
            content.putIfAbsent("images", new ArrayList<>());
        }
        return content;
    }

    private void normalizeMerged(Map<String, Object> content, ReportType type) {
        Set<String> allowed = type == ReportType.DAILY
                ? Set.of("learningContent", "gains", "problems", "nextPlan", "links", "images")
                : Set.of("summary", "achievements", "reflections", "nextWeekPlan", "links", "images");
        if (!allowed.containsAll(content.keySet())) throw bad();
        for (String key : allowed) {
            if (!content.containsKey(key)) {
                content.put(key, "links".equals(key) || "images".equals(key)
                        ? new ArrayList<>()
                        : key.equals("gains") || key.equals("achievements")
                                || key.equals("learningContent") || key.equals("summary")
                        ? "" : null);
            }
        }
    }

    private String text(Object value, int limit) {
        if (value == null) return null;
        if (!(value instanceof String text) || text.length() > limit) throw bad();
        return text;
    }

    private List<String> links(Object value) {
        if (value == null) return new ArrayList<>();
        if (!(value instanceof List<?> list) || list.size() > 10) throw bad();
        List<String> result = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof String link) || link.length() > 2048) throw bad();
            try {
                URI uri = URI.create(link);
                if (!uri.isAbsolute() || !("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))) throw bad();
            } catch (IllegalArgumentException error) {
                throw bad();
            }
            result.add(link);
        }
        return result;
    }

    private int limit(ReportType type, String key) {
        if (key.equals("learningContent") || key.equals("gains") || key.equals("summary") || key.equals("achievements"))
            return 10000;
        return 5000;
    }

    private LocalDateTime periodEnd(ReportType type, Report row) {
        LocalDate day = type == ReportType.DAILY ? row.getReportDate() : row.getWeekEnd();
        return day.atTime(23, 59, 59).atZone(BUSINESS_ZONE).toLocalDateTime();
    }

    private LocalDateTime periodEnd(ReportType type, ReportMapper.ReportListRow row) {
        LocalDate day = type == ReportType.DAILY ? row.reportDate() : row.weekEnd();
        return day.atTime(23, 59, 59).atZone(BUSINESS_ZONE).toLocalDateTime();
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value);
        } catch (java.time.format.DateTimeParseException error) {
            throw bad();
        }
    }

    private boolean validScoreStatus(String value) {
        return Set.of("NOT_REQUESTED", "QUEUED", "PROCESSING", "SCORED", "RETRYING", "REVIEW_REQUIRED", "MANUAL")
                .contains(value);
    }

    private String dateStr(LocalDate value) {
        return value == null ? null : value.toString();
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 200) throw bad();
    }

    private static ApiException bad() {
        return new ApiException(400, ErrorCode.INVALID_REQUEST);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
