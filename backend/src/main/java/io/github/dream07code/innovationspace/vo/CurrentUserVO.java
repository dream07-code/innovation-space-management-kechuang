package io.github.dream07code.innovationspace.vo;

/** /auth/me 的响应：身份 + 改密标记 + 账号/成员状态 + 基本资料。 */
public record CurrentUserVO(
        UserIdentityVO user,
        boolean mustChangePassword,
        String accountStatus,
        String membershipStatus,
        MemberProfileVO profile) {
}
