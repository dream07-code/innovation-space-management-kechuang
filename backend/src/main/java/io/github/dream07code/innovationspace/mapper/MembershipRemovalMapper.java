package io.github.dream07code.innovationspace.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
  * 成员移出（不活跃自动移除）专用查询：候选扫描、app_user/member/report 的 FOR UPDATE
  * 行锁与移出后的关联收尾，SQL 见 resources/mapper/MembershipRemovalMapper.xml。
  * 锁顺序固定为先 app_user 后 member，与并发补交日报的路径保持一致，避免死锁。
  */
@Mapper
public interface MembershipRemovalMapper {

    /** 移出候选：状态 ACTIVE 且角色为 STUDENT 的成员。 */
    record Candidate(Long memberId) {}

    /** 行锁下的成员快照：只取判活需要的两列。 */
    record ActiveMember(Long id, LocalDateTime membershipStartedAt) {}

    /** 候选扫描：memberId 传 null 表示整批（受 limit 限制），传值则只看该成员。 */
    List<Candidate> selectCandidates(@Param("memberId") Long memberId, @Param("limit") int limit);

    /** 锁定成员对应账号（先于 member 行锁），返回账号 id；成员没有账号时为 null。 */
    Long selectUserIdByMemberIdForUpdate(@Param("memberId") long memberId);

    /** 行锁取 ACTIVE 成员；成员不存在或已非 ACTIVE 时为 null。 */
    ActiveMember selectActiveMemberForUpdate(@Param("memberId") long memberId);

    /** 锁定范围内最近一次已提交日报时间（含锁内重查新提交），没有则为 null。 */
    LocalDateTime selectLatestDailySubmittedAt(
            @Param("memberId") long memberId, @Param("since") LocalDateTime since);

    /** 成员移出后，把其在途评分任务批量置为 STALE。 */
    int markScoringTasksStale(
            @Param("memberId") long memberId,
            @Param("finishedAt") LocalDateTime finishedAt,
            @Param("updatedAt") LocalDateTime updatedAt);

    /** 吊销成员账号的全部会话；已吊销的保留原吊销时间。 */
    int revokeAuthSessions(
            @Param("userId") long userId,
            @Param("revokedAt") LocalDateTime revokedAt,
            @Param("revokeReason") String revokeReason);
}
