package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/** 负责人看板的学生明细，按积分降序；同分并列同名次（directionRank）。 */
public record LeaderStudentVO(
        String memberId,
        String displayName,
        String membershipStatus,
        OffsetDateTime lastDailyAt,
        OffsetDateTime lastWeeklyAt,
        int points,
        Integer directionRank) {
}
