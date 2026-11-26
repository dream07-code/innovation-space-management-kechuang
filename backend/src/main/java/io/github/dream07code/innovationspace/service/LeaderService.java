package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.dto.LeaderAppointRequest;
import io.github.dream07code.innovationspace.dto.LeaderUpdateRequest;
import io.github.dream07code.innovationspace.dto.MemberReasonRequest;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.MemberVO;

/** 方向负责人的任命、维护与撤销，全部仅学院管理员可用。 */
public interface LeaderService {

    PageResult<MemberVO> list(SessionPrincipal actor, int page, int size, String directionId);

    /** 任命：学生转负责人并授权方向，幂等。 */
    MemberVO appoint(long id, LeaderAppointRequest request, SessionPrincipal actor);

    MemberVO update(long id, LeaderUpdateRequest request, SessionPrincipal actor);

    /** 撤销：降回学生并清空授权，幂等。 */
    MemberVO revoke(long id, MemberReasonRequest request, SessionPrincipal actor);
}
