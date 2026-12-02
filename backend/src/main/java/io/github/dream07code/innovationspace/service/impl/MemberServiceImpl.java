package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.Ids;
import io.github.dream07code.innovationspace.converter.MemberConverter;
import io.github.dream07code.innovationspace.dto.MemberCorrectionRequest;
import io.github.dream07code.innovationspace.dto.MemberCreateRequest;
import io.github.dream07code.innovationspace.dto.MemberPointsRequest;
import io.github.dream07code.innovationspace.dto.MemberReasonRequest;
import io.github.dream07code.innovationspace.dto.MemberRestoreRequest;
import io.github.dream07code.innovationspace.dto.MemberUpdateRequest;
import io.github.dream07code.innovationspace.dto.Versioned;
import io.github.dream07code.innovationspace.entity.ApiIdempotency;
import io.github.dream07code.innovationspace.entity.AppUser;
import io.github.dream07code.innovationspace.entity.AssessmentAnswerSheet;
import io.github.dream07code.innovationspace.entity.AssessmentReviewEntity;
import io.github.dream07code.innovationspace.entity.AssessmentSubmission;
import io.github.dream07code.innovationspace.entity.AuditLog;
import io.github.dream07code.innovationspace.entity.AuthSession;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.entity.PointLedger;
import io.github.dream07code.innovationspace.entity.Report;
import io.github.dream07code.innovationspace.mapper.ApiIdempotencyMapper;
import io.github.dream07code.innovationspace.mapper.AppUserMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentAnswerSheetMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentReviewEntityMapper;
import io.github.dream07code.innovationspace.mapper.AssessmentSubmissionMapper;
import io.github.dream07code.innovationspace.mapper.AuditLogMapper;
import io.github.dream07code.innovationspace.mapper.AuthSessionMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper.MemberRow;
import io.github.dream07code.innovationspace.mapper.PointLedgerMapper;
import io.github.dream07code.innovationspace.mapper.ReportMapper;
import io.github.dream07code.innovationspace.mapper.ReportScoringTaskMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.PasswordService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.MemberService;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.innovationspace.service.support.InactivityPolicy;
import io.github.dream07code.innovationspace.service.support.MemberScopePolicy;
import io.github.dream07code.innovationspace.vo.MemberVO;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MemberServiceImpl implements MemberService {

    private static final Set<String> MEMBERSHIP_STATUSES = Set.of("ACTIVE", "REMOVED");

    private final MemberMapper members;
    private final AppUserMapper appUsers;
    private final MemberAccess access;
    private final PasswordService passwords;
    private final IdempotencyService idempotency;
    private final PointLedgerService points;
    private final AuditLogMapper auditLogs;
    private final ApiIdempotencyMapper idempotencyLogs;
    private final AuthSessionMapper sessions;
    private final ReportMapper reports;
    private final PointLedgerMapper pointLedger;
    private final AssessmentSubmissionMapper submissions;
    private final AssessmentReviewEntityMapper reviews;
    private final AssessmentAnswerSheetMapper answerSheets;
    private final ReportScoringTaskMapper scoringTasks;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String initialPassword;

    public MemberServiceImpl(
            MemberMapper members,
            AppUserMapper appUsers,
            MemberAccess access,
            PasswordService passwords,
            IdempotencyService idempotency,
            PointLedgerService points,
            AuditLogMapper auditLogs,
            ApiIdempotencyMapper idempotencyLogs,
            AuthSessionMapper sessions,
            ReportMapper reports,
            PointLedgerMapper pointLedger,
            AssessmentSubmissionMapper submissions,
            AssessmentReviewEntityMapper reviews,
            AssessmentAnswerSheetMapper answerSheets,
            ReportScoringTaskMapper scoringTasks,
            PlatformTransactionManager manager,
            Clock clock,
            @Value("${app.auth.initial-password:}") String initialPassword) {
        this.members = members;
        this.appUsers = appUsers;
        this.access = access;
        this.passwords = passwords;
        this.idempotency = idempotency;
        this.points = points;
        this.auditLogs = auditLogs;
        this.idempotencyLogs = idempotencyLogs;
        this.sessions = sessions;
        this.reports = reports;
        this.pointLedger = pointLedger;
        this.submissions = submissions;
        this.reviews = reviews;
        this.answerSheets = answerSheets;
        this.scoringTasks = scoringTasks;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.initialPassword = initialPassword;
    }

    @Override
    public PageResult<MemberVO> list(
            SessionPrincipal actor, int page, int size, String directionId, String keyword, String status) {
        MemberScopePolicy.staff(actor);
        if (page < 1 || size < 1 || size > 200) {
            throw ApiException.bad("page/size: 分页参数必须是 1 到 200");
        }
        Long requestedDirection = Ids.optionalId(directionId);
        if (requestedDirection != null) {
            MemberScopePolicy.direction(actor, requestedDirection);
        }
        if (keyword != null && keyword.length() > 100) {
            throw ApiException.bad("keyword: 关键字最长 100 字符");
        }
        if (status != null && !MEMBERSHIP_STATUSES.contains(status)) {
            throw ApiException.bad("status: 取值只能是 ACTIVE 或 REMOVED");
        }
        var result = members.listRows(
                com.baomidou.mybatisplus.extension.plugins.pagination.Page.of(page, size),
                "COLLEGE_ADMIN".equals(actor.role()),
                actor.managedDirectionIds(),
                requestedDirection,
                keyword,
                status);
        return PageResult.of(toVOList(result.getRecords()), page, size, result.getTotal());
    }

    @Override
    public MemberVO get(long id, SessionPrincipal actor) {
        MemberRow row = access.row(id);
        MemberScopePolicy.staff(actor);
        if (!"COLLEGE_ADMIN".equals(actor.role())
                && (!"STUDENT".equals(row.role())
                        || !actor.managedDirectionIds().contains(row.directionId()))) {
            throw ApiException.notFound();
        }
        return toVO(row);
    }

    @Override
    public IdempotentResponse<MemberVO> create(MemberCreateRequest request, SessionPrincipal actor, String key) {
        long directionId = request.directionId();
        access.ensureDirectionEnabled(directionId);
        MemberScopePolicy.direction(actor, directionId);
        if (initialPassword.isBlank()) {
            // 初始口令没配置时宁可拒绝服务，也不能发出没有初始口令的账号。
            throw new ApiException(503, ErrorCode.SERVICE_UNAVAILABLE);
        }
        return idempotency.execute(actor, "POST", "/api/v1/members", key, request, () -> {
            String account = request.studentNo();
            Long accountTaken = appUsers.selectCount(
                    Wrappers.<AppUser>lambdaQuery().eq(AppUser::getAccount, account));
            Long studentNoTaken = members.selectCount(
                    Wrappers.<Member>lambdaQuery().eq(Member::getStudentNo, account));
            if ((accountTaken != null && accountTaken > 0) || (studentNoTaken != null && studentNoTaken > 0)) {
                throw new ApiException(409, ErrorCode.ACCOUNT_ALREADY_EXISTS);
            }
            LocalDateTime now = nowUtc();
            Member member = new Member();
            member.setStudentNo(account);
            member.setDirectionId(directionId);
            member.setName(request.name());
            member.setMajor(request.major());
            member.setClassName(request.className());
            member.setGrade(request.grade());
            member.setContact(request.contact());
            member.setMembershipStatus("ACTIVE");
            member.setJoinedAt(now);
            member.setMembershipStartedAt(now);
            member.setCreatedAt(now);
            member.setUpdatedAt(now);
            members.insert(member);
            AppUser user = new AppUser();
            user.setMemberId(member.getId());
            user.setAccount(account);
            user.setPasswordHash(passwords.encode(initialPassword));
            user.setRole("STUDENT");
            user.setMustChangePassword(true);
            user.setStatus("ENABLED");
            user.setDisplayName(request.name());
            user.setCreatedAt(now);
            user.setUpdatedAt(now);
            appUsers.insert(user);
            access.audit(actor, "MEMBER_CREATED", member.getId(), "Created member");
            return new IdempotentResponse<>(201, ApiResponse.success(toVO(access.row(member.getId()))));
        });
    }

    @Override
    public MemberVO update(long id, MemberUpdateRequest request, SessionPrincipal actor) {
        if (request.hasNoChanges()) {
            throw ApiException.bad("至少要携带一个要修改的字段");
        }
        get(id, actor);
        if (request.isDirectionIdProvided() && request.getDirectionId() == null) {
            throw ApiException.bad("directionId: 改方向时必须提供方向 id");
        }
        return tx.execute(status -> {
            access.lockForUpdate(id, actor, request.version());
            MemberRow before = access.lockedRow(id);
            if (!"STUDENT".equals(before.role())) {
                throw ApiException.forbidden();
            }
            if (request.isDirectionIdProvided()) {
                MemberScopePolicy.admin(actor);
                access.ensureDirectionEnabled(request.getDirectionId());
            }
            var patch = new java.util.LinkedHashMap<String, Object>();
            if (request.isNameProvided()) patch.put("name", request.getName());
            if (request.isMajorProvided()) patch.put("major", request.getMajor());
            if (request.isClassNameProvided()) patch.put("className", request.getClassName());
            if (request.isGradeProvided()) patch.put("grade", request.getGrade());
            if (request.isContactProvided()) patch.put("contact", request.getContact());
            if (request.isDirectionIdProvided()) patch.put("directionId", request.getDirectionId());
            access.patchProfile(id, patch);
            access.audit(actor, "MEMBER_UPDATED", id, "Updated member profile");
            return toVO(access.row(id));
        });
    }

    @Override
    public IdempotentResponse<MemberVO> adminAction(
            long memberId,
            Versioned request,
            SessionPrincipal actor,
            String key,
            String path,
            Supplier<MemberVO> operation) {
        MemberScopePolicy.admin(actor);
        return idempotency.execute(actor, "POST", path, key, request, () -> {
            access.lockForUpdate(memberId, actor, request.version());
            return new IdempotentResponse<>(200, ApiResponse.success(operation.get()));
        });
    }

    @Override
    public MemberVO correct(long id, MemberCorrectionRequest request, SessionPrincipal actor) {
        String number = request.newStudentNo();
        MemberRow before = access.row(id);
        long targetUser = before.userId();
        Long accountTaken = appUsers.selectCount(Wrappers.<AppUser>lambdaQuery()
                .eq(AppUser::getAccount, number)
                .ne(AppUser::getId, targetUser));
        Long studentNoTaken = members.selectCount(Wrappers.<Member>lambdaQuery()
                .eq(Member::getStudentNo, number)
                .ne(Member::getId, id));
        if ((accountTaken != null && accountTaken > 0) || (studentNoTaken != null && studentNoTaken > 0)) {
            throw new ApiException(409, ErrorCode.ACCOUNT_ALREADY_EXISTS);
        }
        members.update(null, Wrappers.<Member>lambdaUpdate()
                .eq(Member::getId, id)
                .set(Member::getStudentNo, number)
                .setSql("version = version + 1")
                .set(Member::getUpdatedAt, nowUtc()));
        appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                .eq(AppUser::getId, targetUser)
                .set(AppUser::getAccount, number));
        access.revokeAllSessions(targetUser, "ACCOUNT_CORRECTED");
        access.auditWithDetail(
                actor,
                "ACCOUNT_CORRECTED",
                id,
                request.reason(),
                "Corrected member account",
                Map.of("oldStudentNo", before.studentNo(), "newStudentNo", number));
        return toVO(access.row(id));
    }

    @Override
    public MemberVO reset(long id, MemberReasonRequest request, SessionPrincipal actor) {
        if (initialPassword.isBlank()) {
            throw new ApiException(503, ErrorCode.SERVICE_UNAVAILABLE);
        }
        long user = access.row(id).userId();
        appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                .eq(AppUser::getId, user)
                .set(AppUser::getPasswordHash, passwords.encode(initialPassword))
                .set(AppUser::getMustChangePassword, true));
        members.update(null, Wrappers.<Member>lambdaUpdate()
                .eq(Member::getId, id)
                .setSql("version = version + 1")
                .set(Member::getUpdatedAt, nowUtc()));
        access.revokeAllSessions(user, "PASSWORD_RESET");
        access.audit(actor, "PASSWORD_RESET", id, request.reason(), "Reset member password");
        return toVO(access.row(id));
    }

    @Override
    public MemberVO restore(long id, MemberRestoreRequest request, SessionPrincipal actor) {
        Instant now = clock.instant();
        MemberRow before = access.lockedRow(id);
        if (!"STUDENT".equals(before.role()) || !"REMOVED".equals(before.membershipStatus())) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
        points.reverseNonZeroEntries(id, InactivityPolicy.RULE_VERSION, now);
        markScoringTasksStale(id, "MEMBER_RESTORED", now);
        members.update(null, Wrappers.<Member>lambdaUpdate()
                .eq(Member::getId, id)
                .eq(Member::getMembershipStatus, "REMOVED")
                .set(Member::getMembershipStatus, "ACTIVE")
                .set(Member::getMembershipStartedAt, LocalDateTime.ofInstant(now, ZoneOffset.UTC))
                .set(Member::getRemovedAt, null)
                .set(Member::getRemovalReason, null)
                .setSql("version = version + 1")
                .set(Member::getUpdatedAt, LocalDateTime.ofInstant(now, ZoneOffset.UTC)));
        access.revokeAllSessions(before.userId(), "MEMBER_RESTORED");
        access.auditWithDetail(
                actor,
                "MEMBER_RESTORED",
                id,
                request.reason(),
                "Restored removed student",
                Map.of("version", before.version(), "membershipStartedAt", LocalDateTime.ofInstant(now, ZoneOffset.UTC)));
        return toVO(access.row(id));
    }

    @Override
    public MemberVO addPoints(long id, MemberPointsRequest request, SessionPrincipal actor) {
        MemberScopePolicy.admin(actor);
        // 小数与超范围已在 DTO 的 @Digits/@DecimalMax 拦掉；这里取精确整数。
        int amount = request.points().intValueExact();
        return tx.execute(status -> {
            MemberRow before = access.lockedRow(id);
            if (!"STUDENT".equals(before.role())) {
                throw new ApiException(409, ErrorCode.INVALID_STATE);
            }
            long current = access.totalPoints(id);
            if (current + amount > Integer.MAX_VALUE) {
                throw ApiException.bad("points: 累计积分超出上限");
            }
            Instant now = clock.instant();
            PointLedger entry = new PointLedger();
            entry.setMemberId(id);
            entry.setDelta(amount);
            entry.setSource("MANUAL_ADJUSTMENT");
            entry.setBusinessEffectiveAt(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
            entry.setRecordedAt(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
            entry.setRuleVersion("MANUAL_ADMIN_ADD_V1");
            entry.setEventKey("ADMIN_POINTS:" + id + ":" + UUID.randomUUID());
            pointLedger.insert(entry);
            access.auditWithDetail(actor, "POINTS_ADDED", id, null, "Added points to student", Map.of("points", amount));
            return toVO(access.row(id));
        });
    }

    @Override
    public MemberVO resetPoints(long id, MemberReasonRequest request, SessionPrincipal actor) {
        return tx.execute(status -> {
            MemberRow before = access.lockedRow(id);
            if (!"STUDENT".equals(before.role()) || !"ACTIVE".equals(before.membershipStatus())) {
                throw new ApiException(409, ErrorCode.INVALID_STATE);
            }
            int beforeSum = (int) access.totalPoints(id);
            Instant now = clock.instant();
            int reversed = points.reverseNonZeroEntries(id, "ADMIN_POINTS_RESET_V1", now);
            markScoringTasksStale(id, "POINTS_RESET", now);
            access.auditWithDetail(
                    actor,
                    "POINTS_RESET",
                    id,
                    request.reason(),
                    "Reset student points",
                    Map.of("beforeSum", beforeSum, "reversedEntries", reversed));
            return toVO(access.row(id));
        });
    }

    /**
     * 物理删除学生及其登录账号。已有任何业务记录（报告、积分流水、考核提交、
     * 人工批阅、答题卡）时返回 409 MEMBER_IN_USE——历史数据必须保留；审计行
     * 的操作者置空后保留。成功后资源已不存在，响应 data 为 null。
     */
    @Override
    public MemberVO delete(long id, MemberReasonRequest request, SessionPrincipal actor) {
        return tx.execute(status -> {
            MemberRow before = access.lockedRow(id);
            if (!"STUDENT".equals(before.role())) {
                throw new ApiException(409, ErrorCode.INVALID_STATE);
            }
            if (referenced(id)) {
                throw new ApiException(409, ErrorCode.MEMBER_IN_USE);
            }
            long user = before.userId();
            auditLogs.update(null, Wrappers.<AuditLog>lambdaUpdate()
                    .eq(AuditLog::getActorUserId, user)
                    .set(AuditLog::getActorUserId, null));
            idempotencyLogs.delete(Wrappers.<ApiIdempotency>lambdaQuery().eq(ApiIdempotency::getActorUserId, user));
            sessions.delete(Wrappers.<AuthSession>lambdaQuery().eq(AuthSession::getUserId, user));
            appUsers.deleteById(user);
            members.deleteById(id);
            access.auditWithDetail(
                    actor,
                    "MEMBER_DELETED",
                    id,
                    request.reason(),
                    "Deleted student",
                    Map.of("studentNo", before.studentNo(), "name", before.name()));
            return null;
        });
    }

    private boolean referenced(long id) {
        return countedBy(reports.selectCount(Wrappers.<Report>lambdaQuery().eq(Report::getMemberId, id)))
                || countedBy(pointLedger.selectCount(Wrappers.<PointLedger>lambdaQuery().eq(PointLedger::getMemberId, id)))
                || countedBy(submissions.selectCount(Wrappers.<AssessmentSubmission>lambdaQuery().eq(AssessmentSubmission::getMemberId, id)))
                || countedBy(reviews.selectCount(Wrappers.<AssessmentReviewEntity>lambdaQuery().eq(AssessmentReviewEntity::getMemberId, id)))
                || countedBy(answerSheets.selectCount(Wrappers.<AssessmentAnswerSheet>lambdaQuery().eq(AssessmentAnswerSheet::getMemberId, id)));
    }

    private boolean countedBy(Long count) {
        return count != null && count > 0;
    }

    private void markScoringTasksStale(long memberId, String errorCode, Instant at) {
        // 在途评分任务作废：避免僵尸任务事后又把分加回来。
        scoringTasks.markStaleForMember(memberId, errorCode, LocalDateTime.ofInstant(at, ZoneOffset.UTC));
    }

    private List<MemberVO> toVOList(List<MemberRow> rows) {
        List<Long> userIds = rows.stream().map(MemberRow::userId).toList();
        List<Long> memberIds = rows.stream().map(MemberRow::id).toList();
        var scopesById = access.managedDirectionIdsFor(userIds);
        var pointsById = access.totalPointsFor(memberIds);
        return rows.stream()
                .map(row -> MemberConverter.toVO(
                        row,
                        scopesById.getOrDefault(row.userId(), List.of()),
                        pointsById.getOrDefault(row.id(), 0L)))
                .toList();
    }

    private MemberVO toVO(MemberRow row) {
        return MemberConverter.toVO(row, access.managedDirectionIds(row.userId()), access.totalPoints(row.id()));
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
