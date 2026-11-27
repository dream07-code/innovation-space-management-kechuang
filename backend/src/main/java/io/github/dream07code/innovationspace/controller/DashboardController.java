package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.DashboardAdminService;
import io.github.dream07code.innovationspace.service.DashboardLeaderService;
import io.github.dream07code.innovationspace.service.DashboardStudentService;
import io.github.dream07code.innovationspace.vo.DashboardAdminVO;
import io.github.dream07code.innovationspace.vo.DashboardLeaderVO;
import io.github.dream07code.innovationspace.vo.DashboardStudentVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 角色化数据看板：三种角色各自独立的只读聚合接口，权限在服务层逐角色校验。 */
@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardAdminService admins;
    private final DashboardLeaderService leaders;
    private final DashboardStudentService students;

    public DashboardController(
            DashboardAdminService admins, DashboardLeaderService leaders, DashboardStudentService students) {
        this.admins = admins;
        this.leaders = leaders;
        this.students = students;
    }

    @GetMapping("/leader")
    public ApiResponse<DashboardLeaderVO> leaderDashboard(
            @RequestParam(required = false) String range, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(leaders.summary(actor, range));
    }

    @GetMapping("/student")
    public ApiResponse<DashboardStudentVO> studentDashboard(
            @RequestParam(required = false) String range, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(students.summary(actor, range));
    }

    @GetMapping("/admin")
    public ApiResponse<DashboardAdminVO> adminDashboard(
            @RequestParam(required = false) String range, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(admins.summary(actor, range));
    }
}
