package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 成员视图。字段与旧接口逐一对应：id 是字符串、时间带时区偏移、
 * totalPoints 是 point_ledger 的净累计（实时算，不落冗余列）。
 */
public record MemberVO(
        String id,
        String userId,
        String studentNo,
        String name,
        String major,
        String className,
        Integer grade,
        String contact,
        String role,
        String directionId,
        List<String> managedDirectionIds,
        String membershipStatus,
        String accountStatus,
        Boolean mustChangePassword,
        OffsetDateTime joinedAt,
        OffsetDateTime membershipStartedAt,
        OffsetDateTime removedAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        String removalReason,
        Long totalPoints,
        Long version) {
}
