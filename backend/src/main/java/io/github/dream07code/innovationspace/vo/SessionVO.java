package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 登录/刷新成功后的会话信息。user 是当前身份的完整视图（含所辖方向）。 */
public record SessionVO(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        Long refreshExpiresIn,
        boolean mustChangePassword,
        UserIdentityVO user) {
}
