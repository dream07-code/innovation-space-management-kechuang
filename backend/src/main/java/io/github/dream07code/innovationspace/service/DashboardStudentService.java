package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.DashboardStudentVO;

/** 学生看板，仅 STUDENT 本人可读。 */
public interface DashboardStudentService {

    DashboardStudentVO summary(SessionPrincipal actor, String rangeValue);
}
