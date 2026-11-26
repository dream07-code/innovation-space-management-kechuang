package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.entity.AppUser;
import io.github.dream07code.innovationspace.entity.Direction;
import io.github.dream07code.innovationspace.entity.LeaderDirectionScope;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.mapper.AppUserMapper;
import io.github.dream07code.innovationspace.mapper.DirectionMapper;
import io.github.dream07code.innovationspace.mapper.LeaderDirectionScopeMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper.MemberRow;
import io.github.dream07code.innovationspace.mapper.MemberMapper.PointsRow;
import io.github.dream07code.innovationspace.mapper.MemberMapper.ScopeRow;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.service.AuditService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 人员模块的内部协作件：行锁、资料修改、授权方向、会话撤销这些跨服务（人员/负责人）共用的动作
 * 都收在这里。不对外暴露——MemberService/LeaderService 之外的任何代码都不应该碰它。
 */
@Component
class MemberAccess {

    private final MemberMapper members;
    private final AppUserMapper appUsers;
    private final LeaderDirectionScopeMapper scopes;
    private final DirectionMapper directions;
    private final SessionService sessions;
    private final AuditService audit;
    private final Clock clock;

    MemberAccess(
            MemberMapper members,
            AppUserMapper appUsers,
            LeaderDirectionScopeMapper scopes,
            DirectionMapper directions,
            SessionService sessions,
            AuditService audit,
            Clock clock) {
        this.members = members;
        this.appUsers = appUsers;
        this.scopes = scopes;
        this.directions = directions;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    /** 详情行（不加锁）。不存在一律 404，不区分"没这个人"和"不属于你"。 */
    MemberRow row(long id) {
        MemberRow row = members.findRow(id);
        if (row == null) {
            throw ApiException.notFound();
        }
        return row;
    }

    /** 详情行加行锁，必须在事务内调用。 */
    MemberRow lockedRow(long id) {
        MemberRow row = members.lockRow(id);
        if (row == null) {
            throw ApiException.notFound();
        }
        return row;
    }

    void ensureDirectionEnabled(long directionId) {
        Long enabled = directions.selectCount(Wrappers.<Direction>lambdaQuery()
                .eq(Direction::getId, directionId)
                .eq(Direction::getEnabled, true));
        if (enabled == null || enabled != 1) {
            throw ApiException.bad("directionId: 方向不存在或已停用");
        }
    }

    /**
     * 写操作前的统一加锁与校验：按 id 顺序锁双方账号（避免并发管理操作互相等出死锁）、
     * 核对当前会话、非管理员核对方向授权（同样加锁防并发改授权）、最后校验乐观锁版本。
     */
    void lockForUpdate(long id, SessionPrincipal actor, Long expectedVersion) {
        if (expectedVersion == null || expectedVersion < 1) {
            throw ApiException.bad("version 必须是正整数");
        }
        MemberRow target = row(id);
        appUsers.selectList(Wrappers.<AppUser>lambdaQuery()
                .in(AppUser::getId, List.of(actor.userId(), target.userId()))
                .orderByAsc(AppUser::getId)
                .last("FOR UPDATE"));
        AppUser current = appUsers.selectOne(Wrappers.<AppUser>lambdaQuery()
                .eq(AppUser::getId, actor.userId())
                .last("FOR UPDATE"));
        if (current == null
                || current.getAuthRevision() != actor.authRevision()
                || !"ENABLED".equals(current.getStatus())
                || !actor.role().equals(current.getRole())) {
            throw new ApiException(401, ErrorCode.UNAUTHORIZED);
        }
        MemberRow refreshed = lockedRow(id);
        if (!"COLLEGE_ADMIN".equals(actor.role())) {
            boolean inScope = !"STUDENT".equals(refreshed.role())
                    || !scopes.selectList(Wrappers.<LeaderDirectionScope>lambdaQuery()
                            .eq(LeaderDirectionScope::getUserId, actor.userId())
                            .eq(LeaderDirectionScope::getDirectionId, refreshed.directionId())
                            .last("FOR UPDATE"))
                            .isEmpty();
            if (!inScope) {
                throw ApiException.forbidden();
            }
        }
        Object versionValue = members.selectObjs(Wrappers.<Member>lambdaQuery()
                        .select(Member::getVersion)
                        .eq(Member::getId, id)
                        .last("FOR UPDATE"))
                .stream()
                .findFirst()
                .orElse(null);
        if (versionValue == null) {
            throw ApiException.notFound();
        }
        if (expectedVersion != ((Number) versionValue).longValue()) {
            throw new ApiException(409, ErrorCode.VERSION_CONFLICT);
        }
    }

    /** 只改 provided 里出现的字段（值可为 null = 清空该字段）；改姓名时同步登录账号的显示名。 */
    void patchProfile(long id, Map<String, Object> provided) {
        if (provided.isEmpty()) {
            return;
        }
        var update = Wrappers.<Member>lambdaUpdate().eq(Member::getId, id);
        if (provided.containsKey("name")) {
            update.set(Member::getName, provided.get("name"));
        }
        if (provided.containsKey("major")) {
            update.set(Member::getMajor, provided.get("major"));
        }
        if (provided.containsKey("className")) {
            update.set(Member::getClassName, provided.get("className"));
        }
        if (provided.containsKey("grade")) {
            update.set(Member::getGrade, provided.get("grade"));
        }
        if (provided.containsKey("contact")) {
            update.set(Member::getContact, provided.get("contact"));
        }
        if (provided.containsKey("directionId")) {
            update.set(Member::getDirectionId, provided.get("directionId"));
        }
        update.setSql("version = version + 1").set(Member::getUpdatedAt, nowUtc());
        members.update(null, update);
        if (provided.containsKey("name")) {
            appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                    .eq(AppUser::getMemberId, id)
                    .set(AppUser::getDisplayName, provided.get("name")));
        }
    }

    /** 批量取一批账号的授权方向（id 转字符串），列表页一次查完，避免逐行回查。 */
    Map<Long, List<String>> managedDirectionIdsFor(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<ScopeRow>> grouped = scopes.selectList(Wrappers.<LeaderDirectionScope>lambdaQuery()
                        .in(LeaderDirectionScope::getUserId, userIds)
                        .orderByAsc(LeaderDirectionScope::getDirectionId))
                .stream()
                .map(s -> new ScopeRow(s.getUserId(), s.getDirectionId()))
                .collect(Collectors.groupingBy(ScopeRow::userId));
        return userIds.stream()
                .collect(Collectors.toMap(
                        Function.identity(),
                        uid -> grouped.getOrDefault(uid, List.of()).stream()
                                .map(s -> String.valueOf(s.directionId()))
                                .toList()));
    }

    List<String> managedDirectionIds(long userId) {
        return managedDirectionIdsFor(List.of(userId)).getOrDefault(userId, List.of());
    }

    /** 批量取净积分，键是成员 id；没有流水的成员不在结果里，取时按 0 兜底。 */
    Map<Long, Long> totalPointsFor(Collection<Long> memberIds) {
        if (memberIds.isEmpty()) {
            return Map.of();
        }
        return members.pointsFor(List.copyOf(memberIds)).stream()
                .collect(Collectors.toMap(PointsRow::memberId, PointsRow::total));
    }

    long totalPoints(long memberId) {
        return totalPointsFor(List.of(memberId)).getOrDefault(memberId, 0L);
    }

    /** 撤销某账号全部会话并递增 auth_revision：所有已发 token 立即失效。 */
    void revokeAllSessions(long userId, String reason) {
        sessions.revokeAllForUser(userId, reason);
    }

    /** 人员域审计（无原因字段的操作）。 */
    void audit(SessionPrincipal actor, String action, long memberId, String summary) {
        audit.record(actor, action, "MEMBER", memberId, summary);
    }

    /** 人员域审计，带原因无附加细节。 */
    void audit(SessionPrincipal actor, String action, long memberId, String reason, String summary) {
        audit.recordWithDetail(actor, action, "MEMBER", memberId, reason, summary, null);
    }

    /** 人员域审计，带原因与附加细节，一次写入完成。 */
    void auditWithDetail(
            SessionPrincipal actor,
            String action,
            long memberId,
            String reason,
            String summary,
            Map<String, Object> detail) {
        audit.recordWithDetail(actor, action, "MEMBER", memberId, reason, summary, detail);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
