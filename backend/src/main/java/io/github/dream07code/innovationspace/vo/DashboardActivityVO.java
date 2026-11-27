package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;

/** 看板近期动态：审计与考核审计混排，按时间倒序取前 10。 */
public record DashboardActivityVO(String type, OffsetDateTime occurredAt, String summary) {
}
