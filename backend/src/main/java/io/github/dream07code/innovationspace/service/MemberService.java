package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.dto.MemberCorrectionRequest;
import io.github.dream07code.innovationspace.dto.MemberCreateRequest;
import io.github.dream07code.innovationspace.dto.MemberPointsRequest;
import io.github.dream07code.innovationspace.dto.MemberReasonRequest;
import io.github.dream07code.innovationspace.dto.MemberRestoreRequest;
import io.github.dream07code.innovationspace.dto.MemberUpdateRequest;
import io.github.dream07code.innovationspace.dto.Versioned;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.MemberVO;
import java.util.function.Supplier;

/** 人员管理：学生账号只能由负责人或管理员创建；所有越权访问一律 404，避免用 id 探测。 */
public interface MemberService {

    PageResult<MemberVO> list(
            SessionPrincipal actor, int page, int size, String directionId, String keyword, String status);

    MemberVO get(long id, SessionPrincipal actor);

    IdempotentResponse<MemberVO> create(MemberCreateRequest request, SessionPrincipal actor, String key);

    MemberVO update(long id, MemberUpdateRequest request, SessionPrincipal actor);

    /**
     * 管理操作的统一外壳：管理员校验 + 幂等 + 行锁与版本校验，然后执行 operation。
     * 供人员与负责人两个模块的管理端点复用。
     */
    IdempotentResponse<MemberVO> adminAction(
            long memberId, Versioned request, SessionPrincipal actor, String key, String path, Supplier<MemberVO> operation);

    MemberVO correct(long id, MemberCorrectionRequest request, SessionPrincipal actor);

    MemberVO reset(long id, MemberReasonRequest request, SessionPrincipal actor);

    MemberVO restore(long id, MemberRestoreRequest request, SessionPrincipal actor);

    MemberVO addPoints(long id, MemberPointsRequest request, SessionPrincipal actor);

    /** 物理删除，有业务记录时 409；成功后资源已不存在，data 为 null。 */
    MemberVO delete(long id, MemberReasonRequest request, SessionPrincipal actor);

    MemberVO resetPoints(long id, MemberReasonRequest request, SessionPrincipal actor);
}
