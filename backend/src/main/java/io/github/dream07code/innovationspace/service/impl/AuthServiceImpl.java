package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.config.DatabaseSchemaGuard;
import io.github.dream07code.innovationspace.entity.AppUser;
import io.github.dream07code.innovationspace.entity.LeaderDirectionScope;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.mapper.AppUserMapper;
import io.github.dream07code.innovationspace.mapper.LeaderDirectionScopeMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.security.PasswordService;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.service.AuditService;
import io.github.dream07code.innovationspace.service.AuthService;
import io.github.dream07code.innovationspace.vo.CurrentUserVO;
import io.github.dream07code.innovationspace.vo.MemberProfileVO;
import io.github.dream07code.innovationspace.vo.UserIdentityVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthServiceImpl implements AuthService {

    private final AppUserMapper appUsers;
    private final LeaderDirectionScopeMapper scopes;
    private final MemberMapper members;
    private final PasswordService passwords;
    private final SessionService sessions;
    private final AuditService audit;
    private final DatabaseSchemaGuard schema;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String initialPassword;
    private final String dummyHash;

    public AuthServiceImpl(
            AppUserMapper appUsers,
            LeaderDirectionScopeMapper scopes,
            MemberMapper members,
            PasswordService passwords,
            SessionService sessions,
            AuditService audit,
            DatabaseSchemaGuard schema,
            PlatformTransactionManager manager,
            Clock clock,
            @Value("${app.auth.initial-password:}") String initialPassword) {
        this.appUsers = appUsers;
        this.scopes = scopes;
        this.members = members;
        this.passwords = passwords;
        this.sessions = sessions;
        this.audit = audit;
        this.schema = schema;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.initialPassword = initialPassword;
        // 账号不存在时也走一次哈希比较，让"没有这个账号"和"密码不对"耗时一致，防时序探测。
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Override
    public SessionService.IssuedSession login(String account, String password) {
        schema.requireCurrentSchema();
        return tx.execute(status -> {
            AppUser user = appUsers.selectOne(Wrappers.<AppUser>lambdaQuery()
                    .eq(AppUser::getAccount, account)
                    .last("FOR UPDATE"));
            if (user == null) {
                passwords.matches(password, dummyHash);
                throw invalidCredentials();
            }
            if (!passwords.matches(password, user.getPasswordHash())) {
                throw invalidCredentials();
            }
            if (!"ENABLED".equals(user.getStatus())) {
                throw invalidCredentials();
            }
            SessionService.IssuedSession issued;
            try {
                issued = sessions.issueForUser(user.getId());
            } catch (ApiException ex) {
                // 发不出会话（如成员已被移出）统一表现成凭据错误，不泄露具体原因。
                throw invalidCredentials();
            }
            appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                    .eq(AppUser::getId, user.getId())
                    .set(AppUser::getLastLoginAt, nowUtc()));
            audit.record(user.getId(), "LOGIN_SUCCESS", "USER", user.getId(), "Login successful");
            return issued;
        });
    }

    @Override
    public SessionService.RefreshResult refresh(String refreshToken) {
        return sessions.rotateRefresh(refreshToken);
    }

    @Override
    public void changePassword(SessionPrincipal principal, String oldPassword, String newPassword) {
        schema.requireCurrentSchema();
        tx.executeWithoutResult(status -> {
            AppUser user = appUsers.selectOne(Wrappers.<AppUser>lambdaQuery()
                    .eq(AppUser::getId, principal.userId())
                    .last("FOR UPDATE"));
            if (user == null
                    || !"ENABLED".equals(user.getStatus())
                    || user.getAuthRevision() != principal.authRevision()) {
                throw new ApiException(401, ErrorCode.UNAUTHORIZED);
            }
            if (!passwords.matches(oldPassword, user.getPasswordHash())) {
                throw new ApiException(400, ErrorCode.OLD_PASSWORD_INVALID);
            }
            try {
                passwords.validateNewPassword(newPassword, user.getPasswordHash(), initialPassword);
            } catch (IllegalArgumentException ex) {
                throw new ApiException(400, ErrorCode.PASSWORD_POLICY_VIOLATION);
            }
            appUsers.update(null, Wrappers.<AppUser>lambdaUpdate()
                    .eq(AppUser::getId, principal.userId())
                    .set(AppUser::getPasswordHash, passwords.encode(newPassword))
                    .set(AppUser::getMustChangePassword, false)
                    .set(AppUser::getUpdatedAt, nowUtc()));
            // 撤全部旧会话并递增 auth_revision：改密后所有已发 token 立即失效。
            sessions.revokeAllForUser(principal.userId(), "PASSWORD_CHANGED");
            audit.record(principal.userId(), "PASSWORD_CHANGED", "USER", principal.userId(), "Password changed");
        });
    }

    @Override
    public UserIdentityVO identity(long userId) {
        AppUser user = appUsers.selectById(userId);
        if (user == null) {
            throw ApiException.notFound();
        }
        String directionId = null;
        if (user.getMemberId() != null) {
            Member member = members.selectById(user.getMemberId());
            directionId = member == null ? null : String.valueOf(member.getDirectionId());
        }
        List<String> managed = scopes.selectList(Wrappers.<LeaderDirectionScope>lambdaQuery()
                        .eq(LeaderDirectionScope::getUserId, userId)
                        .orderByAsc(LeaderDirectionScope::getDirectionId))
                .stream()
                .map(scope -> String.valueOf(scope.getDirectionId()))
                .toList();
        return new UserIdentityVO(
                String.valueOf(userId),
                user.getMemberId() == null ? null : String.valueOf(user.getMemberId()),
                user.getAccount(),
                user.getDisplayName(),
                user.getRole(),
                directionId,
                managed);
    }

    @Override
    public CurrentUserVO me(SessionPrincipal principal) {
        UserIdentityVO identity = identity(principal.userId());
        String membershipStatus = null;
        MemberProfileVO profile = MemberProfileVO.empty();
        if (principal.memberId() != null) {
            Member member = members.selectById(principal.memberId());
            if (member != null) {
                membershipStatus = member.getMembershipStatus();
                profile = new MemberProfileVO(
                        member.getStudentNo(),
                        member.getMajor(),
                        member.getClassName(),
                        member.getGrade(),
                        member.getContact());
            }
        }
        return new CurrentUserVO(identity, principal.mustChangePassword(), "ENABLED", membershipStatus, profile);
    }

    private ApiException invalidCredentials() {
        return new ApiException(401, ErrorCode.INVALID_CREDENTIALS);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
