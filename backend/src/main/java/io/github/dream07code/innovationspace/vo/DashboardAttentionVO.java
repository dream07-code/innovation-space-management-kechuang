package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/**
 * 看板待关注条目。type 决定排序优先级（评分失败 > 待人工复核 > 待判题 > 其余）；
 * status 是该条目在对应业务表里的状态原文。
 */
public record DashboardAttentionVO(
        String type,
        String memberId,
        String displayName,
        String directionName,
        OffsetDateTime occurredAt,
        String status) {
}
