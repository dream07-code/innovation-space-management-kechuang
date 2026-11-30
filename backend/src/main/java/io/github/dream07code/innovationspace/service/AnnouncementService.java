package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.dto.AnnouncementCreateRequest;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.AnnouncementListVO;
import io.github.dream07code.innovationspace.vo.AnnouncementVO;

public interface AnnouncementService {

    /** 发布公告（学院级或方向级），带幂等键。 */
    IdempotentResponse<AnnouncementVO> create(
            AnnouncementCreateRequest request, SessionPrincipal actor, String key);

    /** 当前用户可见且未撤回的公告（学院级 + 本人相关方向），created_at 倒序。 */
    AnnouncementListVO list(SessionPrincipal actor);

    /** 撤回公告（软删除），重复撤回幂等返回现状。 */
    IdempotentResponse<AnnouncementVO> withdraw(long announcementId, SessionPrincipal actor, String key);
}
