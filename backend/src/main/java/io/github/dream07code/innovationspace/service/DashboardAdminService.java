package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.DashboardAdminVO;

/** 学院管理员看板，仅 COLLEGE_ADMIN 可读。 */
public interface DashboardAdminService {

    DashboardAdminVO summary(SessionPrincipal actor, String rangeValue);
}
