package io.github.dream07code.innovationspace.service;

/** 成员不活跃自动移出：按 14 个完整自然日规则批量或单个移出，并收尾积分、会话与审计。 */
public interface MembershipRemovalService {

    /** 扫描一批到期成员并逐个移出，返回实际移出人数；单成员失败不中断整批。 */
    int removeDueMembers();

    /** 移出单个到期成员；不是候选或未到期返回 false。 */
    boolean removeDueMember(long memberId);
}
