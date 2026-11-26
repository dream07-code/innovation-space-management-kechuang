package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.innovationspace.vo.CurrentUserVO;
import io.github.dream07code.innovationspace.vo.UserIdentityVO;

/** 登录、刷新、改密与当前身份查询。会话细节都在 SessionService（security 层），这里只做编排与审计。 */
public interface AuthService {

    SessionService.IssuedSession login(String account, String password);

    SessionService.RefreshResult refresh(String refreshToken);

    void changePassword(SessionPrincipal principal, String oldPassword, String newPassword);

    /** 身份视图：登录/刷新响应里的 user 字段。 */
    UserIdentityVO identity(long userId);

    /** /auth/me：身份 + 改密标记 + 账号/成员状态 + 学生基本资料。 */
    CurrentUserVO me(SessionPrincipal principal);
}
