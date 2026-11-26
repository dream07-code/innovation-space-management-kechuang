package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.Ids;
import io.github.dream07code.innovationspace.converter.MemberConverter;
import io.github.dream07code.innovationspace.dto.LeaderAppointRequest;
import io.github.dream07code.innovationspace.dto.LeaderUpdateRequest;
import io.github.dream07code.innovationspace.dto.MemberReasonRequest;
import io.github.dream07code.innovationspace.entity.AppUser;
import io.github.dream07code.innovationspace.entity.LeaderDirectionScope;
import io.github.dream07code.innovationspace.mapper.AppUserMapper;
import io.github.dream07code.innovationspace.mapper.LeaderDirectionScopeMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper.MemberRow;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.LeaderService;
import io.github.dream07code.innovationspace.service.support.MemberScopePolicy;
import io.github.dream07code.innovationspace.vo.MemberVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LeaderServiceImpl implements LeaderService {

    private static final Set<String> ACCOUNT_STATUSES = Set.of("ENABLED", "DISABLED");

    private final MemberMapper members;
    private final AppUserMapper appUsers;
    private final LeaderDirectionScopeMapper scopes;
    private final MemberAccess access;
    private final Clock clock;

    public LeaderServiceImpl(
            MemberMapper members,
            AppUserMapper appUsers,
            LeaderDirectionScopeMapper scopes,
            MemberAccess access,
            Clock clock) {
        this.members = members;
        this.appUsers = appUsers;
        this.scopes = scopes;
        this.access = access;
        this.clock = clock;
    }

    @Override
    public PageResult<MemberVO> list(SessionPrincipal actor, int page, int size, String directionId) {
        MemberScopePolicy.admin(actor);
        if (page < 1 || size < 1 || size > 200) {
            throw ApiException.bad("page/size: 分页参数必须是 1 到 200");
        }
        Long direction = Ids.optionalId(directionId);
        Page<MemberRow> result = members.listLeaders(Page.of(page, size), direction);
        List<Long> userIds = result.getRecords().stream().map(MemberRow::userId).toList();
        List<Long> memberIds = result.getRecords().stream().map(MemberRow::id).toList();
        var scopesById = access.managedDirectionIdsFor(userIds);
        var pointsById = access.totalPointsFor(memberIds);
        var items = result.getRecords().stream()
                .map(row -> MemberConverter.toVO(
                        row,
                        scopesById.getOrDefault(row.userId(), List.of()),
                        pointsById.getOrDefault(row.id(), 0L)))
                .toList();
        return PageResult.of(items, page, size, result.getTotal());
    }

    @Override
    public MemberVO appoint(long id, LeaderAppointRequest request, SessionPrincipal actor) {
        MemberRow before = access.lockedRow(id);
        Map<String, Object> previous = authorizationSnapshot(before);
        if (!"STUDENT".equals(before.role())
                || !"ACTIVE".equals(before.membershipStatus())
                || !"ENABLED".equals(before.accountStatus())) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
        List<Long> directions = parseDirections(request.managedDirectionIds());
        long user = before.userId();
        appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                .eq(AppUser::getId, user)
                .set(AppUser::getRole, "DIRECTION_LEADER")
                .setSql("auth_revision = auth_revision + 1"));
        grant(user, directions, actor);
        bumpMemberVersion(id);
        // 角色变了：旧 token 立即失效，必须重新登录拿新角色。
        access.revokeAllSessions(user, "LEADER_APPOINTED");
        access.auditWithDetail(
                actor, "LEADER_APPOINTED", id, request.reason(), "Appointed direction leader",
                authorizationDetail(id, previous));
        return toVO(access.row(id));
    }

    @Override
    @Transactional
    public MemberVO update(long id, LeaderUpdateRequest request, SessionPrincipal actor) {
        MemberScopePolicy.admin(actor);
        if (request.hasNoChanges()) {
            throw ApiException.bad("至少要携带一个要修改的字段");
        }
        access.lockForUpdate(id, actor, request.version());
        MemberRow row = access.lockedRow(id);
        if (!"DIRECTION_LEADER".equals(row.role())) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
        Map<String, Object> previous = authorizationSnapshot(row);
        long user = row.userId();
        if (request.isDirectionIdProvided()) {
            if (request.getDirectionId() == null) {
                throw ApiException.bad("directionId: 改方向时必须提供方向 id");
            }
            access.ensureDirectionEnabled(request.getDirectionId());
        }
        if (request.isManagedDirectionIdsProvided()) {
            grant(user, parseDirections(request.getManagedDirectionIds()), actor);
        }
        if (request.isAccountStatusProvided()) {
            if (!ACCOUNT_STATUSES.contains(request.getAccountStatus())) {
                throw ApiException.bad("accountStatus: 取值只能是 ENABLED 或 DISABLED");
            }
            appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                    .eq(AppUser::getId, user)
                    .set(AppUser::getStatus, request.getAccountStatus()));
        }
        var patch = new LinkedHashMap<String, Object>();
        if (request.isNameProvided()) patch.put("name", request.getName());
        if (request.isMajorProvided()) patch.put("major", request.getMajor());
        if (request.isClassNameProvided()) patch.put("className", request.getClassName());
        if (request.isGradeProvided()) patch.put("grade", request.getGrade());
        if (request.isContactProvided()) patch.put("contact", request.getContact());
        if (request.isDirectionIdProvided()) patch.put("directionId", request.getDirectionId());
        access.patchProfile(id, patch);
        if (request.isManagedDirectionIdsProvided() || request.isAccountStatusProvided()) {
            // 授权或账号状态变化影响会话内容：递增 auth_revision 并撤旧 token。
            access.revokeAllSessions(user, "LEADER_CHANGED");
        }
        access.auditWithDetail(
                actor, "LEADER_UPDATED", id, request.getReason(), "Updated direction leader",
                authorizationDetail(id, previous));
        return toVO(access.row(id));
    }

    @Override
    public MemberVO revoke(long id, MemberReasonRequest request, SessionPrincipal actor) {
        MemberRow row = access.lockedRow(id);
        Map<String, Object> previous = authorizationSnapshot(row);
        if (!"DIRECTION_LEADER".equals(row.role())) {
            throw new ApiException(409, ErrorCode.INVALID_STATE);
        }
        long user = row.userId();
        scopes.delete(Wrappers.<LeaderDirectionScope>lambdaQuery().eq(LeaderDirectionScope::getUserId, user));
        appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                .eq(AppUser::getId, user)
                .set(AppUser::getRole, "STUDENT")
                .setSql("auth_revision = auth_revision + 1"));
        bumpMemberVersion(id);
        access.revokeAllSessions(user, "LEADER_REVOKED");
        access.auditWithDetail(
                actor, "LEADER_REVOKED", id, request.reason(), "Revoked direction leader",
                authorizationDetail(id, previous));
        return toVO(access.row(id));
    }

    private List<Long> parseDirections(List<String> values) {
        if (values == null || values.isEmpty()) {
            throw ApiException.bad("managedDirectionIds: 必须至少授权一个方向");
        }
        var ids = new ArrayList<Long>();
        for (String value : values) {
            long directionId = Ids.requireId(value);
            access.ensureDirectionEnabled(directionId);
            if (ids.contains(directionId)) {
                throw ApiException.bad("managedDirectionIds: 同一方向不能重复出现");
            }
            ids.add(directionId);
        }
        return ids;
    }

    /** 授权快照（加锁）：写审计 detail 时对比前后差异。 */
    private Map<String, Object> authorizationSnapshot(MemberRow row) {
        List<Long> scopeIds = scopes.selectList(Wrappers.<LeaderDirectionScope>lambdaQuery()
                        .eq(LeaderDirectionScope::getUserId, row.userId())
                        .orderByAsc(LeaderDirectionScope::getDirectionId)
                        .last("FOR UPDATE"))
                .stream()
                .map(LeaderDirectionScope::getDirectionId)
                .toList();
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("role", row.role());
        snapshot.put("status", row.accountStatus());
        snapshot.put("scopes", scopeIds);
        return snapshot;
    }

    /** 变更前快照 -> 审计 detail：取变更后的加锁快照，对比出新旧差异。 */
    private Map<String, Object> authorizationDetail(long memberId, Map<String, Object> before) {
        Map<String, Object> after = authorizationSnapshot(access.lockedRow(memberId));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("oldRole", before.get("role"));
        detail.put("newRole", after.get("role"));
        detail.put("oldStatus", before.get("status"));
        detail.put("newStatus", after.get("status"));
        detail.put("oldScopes", before.get("scopes"));
        detail.put("newScopes", after.get("scopes"));
        return detail;
    }

    private void grant(long user, List<Long> directionIds, SessionPrincipal actor) {
        scopes.delete(Wrappers.<LeaderDirectionScope>lambdaQuery().eq(LeaderDirectionScope::getUserId, user));
        for (Long directionId : directionIds) {
            LeaderDirectionScope scope = new LeaderDirectionScope();
            scope.setUserId(user);
            scope.setDirectionId(directionId);
            scope.setGrantedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
            scope.setGrantedBy(actor.userId());
            scopes.insert(scope);
        }
    }

    private void bumpMemberVersion(long id) {
        members.update(null, Wrappers.<io.github.dream07code.innovationspace.entity.Member>lambdaUpdate()
                .eq(io.github.dream07code.innovationspace.entity.Member::getId, id)
                .setSql("version = version + 1")
                .set(io.github.dream07code.innovationspace.entity.Member::getUpdatedAt, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)));
    }

    private MemberVO toVO(MemberRow row) {
        return MemberConverter.toVO(row, access.managedDirectionIds(row.userId()), access.totalPoints(row.id()));
    }
}
