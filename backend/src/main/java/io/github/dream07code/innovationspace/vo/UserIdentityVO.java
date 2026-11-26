package io.github.dream07code.innovationspace.vo;

import java.util.List;

/** 当前登录身份。id 一律十进制字符串；管理员没有 memberId/directionId。 */
public record UserIdentityVO(
        String userId,
        String memberId,
        String account,
        String displayName,
        String role,
        String directionId,
        List<String> managedDirectionIds) {
}
