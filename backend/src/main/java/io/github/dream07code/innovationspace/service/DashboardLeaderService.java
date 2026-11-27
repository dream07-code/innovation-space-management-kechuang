package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.DashboardLeaderVO;

/** 方向负责人看板，仅 DIRECTION_LEADER 可读，数据限定所辖方向。 */
public interface DashboardLeaderService {

    DashboardLeaderVO summary(SessionPrincipal actor, String rangeValue);
}
