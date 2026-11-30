package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.util.Ids;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.converter.AnnouncementConverter;
import io.github.dream07code.innovationspace.dto.AnnouncementCreateRequest;
import io.github.dream07code.innovationspace.entity.Announcement;
import io.github.dream07code.innovationspace.entity.Member;
import io.github.dream07code.innovationspace.mapper.AnnouncementMapper;
import io.github.dream07code.innovationspace.mapper.AnnouncementMapper.AnnouncementView;
import io.github.dream07code.innovationspace.mapper.DirectionMapper;
import io.github.dream07code.innovationspace.mapper.MemberMapper;
import io.github.dream07code.innovationspace.security.IdempotencyService;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AnnouncementService;
import io.github.dream07code.innovationspace.service.AuditService;
import io.github.dream07code.innovationspace.vo.AnnouncementListVO;
import io.github.dream07code.innovationspace.vo.AnnouncementVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
  * 两级站内公告：directionId 为空即学院级（全体可见），非空即方向级
  * （该方向学生、所辖负责人、管理员可见）。创建与撤回走幂等键；审计
  * 记录 scope 与方向，撤回为软删除（置 withdrawn_at），重复撤回幂等。
  */
@Service
public class AnnouncementServiceImpl implements AnnouncementService {
    private static final int LIST_LIMIT = 5;
    private static final String RESOURCE_TYPE = "ANNOUNCEMENT";
    private static final String ACTION_CREATED = "ANNOUNCEMENT_CREATED";
    private static final String ACTION_WITHDRAWN = "ANNOUNCEMENT_WITHDRAWN";
    private static final String ROLE_ADMIN = "COLLEGE_ADMIN";
    private static final String ROLE_LEADER = "DIRECTION_LEADER";
    private static final String PATH_PREFIX = "/api/v1/announcements";

    private final AnnouncementMapper announcementMapper;
    private final MemberMapper memberMapper;
    private final DirectionMapper directionMapper;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final Clock clock;

    public AnnouncementServiceImpl(
            AnnouncementMapper announcementMapper,
            MemberMapper memberMapper,
            DirectionMapper directionMapper,
            IdempotencyService idempotency,
            AuditService audit,
            Clock clock) {
        this.announcementMapper = announcementMapper;
        this.memberMapper = memberMapper;
        this.directionMapper = directionMapper;
        this.idempotency = idempotency;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public IdempotentResponse<AnnouncementVO> create(
            AnnouncementCreateRequest request, SessionPrincipal actor, String key) {
        // 先做不依赖写库的校验与权限判断，再进幂等事务。
        Long directionId = Ids.optionalId(request.directionId());
        requireDirectionExists(directionId);
        requirePublishRole(actor, directionId);
        return idempotency.execute(
                actor,
                "POST",
                PATH_PREFIX,
                key,
                request,
                () -> doCreate(request, actor, directionId));
    }

    private IdempotentResponse<AnnouncementVO> doCreate(
            AnnouncementCreateRequest request, SessionPrincipal actor, Long directionId) {
        Announcement announcement = new Announcement();
        announcement.setTitle(request.title());
        announcement.setContent(request.content());
        announcement.setDirectionId(directionId);
        announcement.setCreatedBy(actor.userId());
        announcement.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        announcementMapper.insert(announcement);
        AnnouncementVO vo = AnnouncementConverter.toVO(requireView(announcement.getId()));
        audit.record(actor, ACTION_CREATED, RESOURCE_TYPE, announcement.getId(), "发布公告");
        return new IdempotentResponse<>(201, ApiResponse.success(vo));
    }

    @Override
    public AnnouncementListVO list(SessionPrincipal actor) {
        boolean admin = ROLE_ADMIN.equals(actor.role());
        List<Long> scopes = admin ? List.of() : visibleDirectionIds(actor);
        List<AnnouncementView> views = announcementMapper.selectVisible(LIST_LIMIT, admin, scopes);
        List<AnnouncementVO> items = AnnouncementConverter.toVOList(views);
        return new AnnouncementListVO(items, items.size());
    }

    @Override
    public IdempotentResponse<AnnouncementVO> withdraw(
            long announcementId, SessionPrincipal actor, String key) {
        return idempotency.execute(
                actor,
                "POST",
                PATH_PREFIX + "/" + announcementId + "/withdraw",
                key,
                Map.of(),
                () -> doWithdraw(announcementId, actor));
    }

    private IdempotentResponse<AnnouncementVO> doWithdraw(long announcementId, SessionPrincipal actor) {
        Announcement locked = announcementMapper.selectByIdForUpdate(announcementId);
        if (locked == null) throw ApiException.notFound();
        requireWithdrawRole(actor, locked);
        if (locked.getWithdrawnAt() != null) {
            // 已撤回：幂等返回现状。
            return new IdempotentResponse<>(200, ApiResponse.success(AnnouncementConverter.toVO(requireView(announcementId))));
        }
        announcementMapper.update(
                null,
                Wrappers.<Announcement>lambdaUpdate()
                        .eq(Announcement::getId, announcementId)
                        .set(Announcement::getWithdrawnAt, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)));
        audit.record(actor, ACTION_WITHDRAWN, RESOURCE_TYPE, announcementId, "撤回公告");
        return new IdempotentResponse<>(200, ApiResponse.success(AnnouncementConverter.toVO(requireView(announcementId))));
    }

    private AnnouncementView requireView(long announcementId) {
        AnnouncementView view = announcementMapper.selectViewById(announcementId);
        if (view == null) throw ApiException.notFound();
        return view;
    }

    /** 学生=本人方向；负责人=所辖方向；管理员=全量（调用方特判，不进来）。 */
    private List<Long> visibleDirectionIds(SessionPrincipal actor) {
        if (ROLE_LEADER.equals(actor.role())) {
            return actor.managedDirectionIds();
        }
        if (actor.memberId() == null) return List.of();
        Member member = memberMapper.selectById(actor.memberId());
        return member == null || member.getDirectionId() == null
                ? List.of()
                : List.of(member.getDirectionId());
    }

    private void requirePublishRole(SessionPrincipal actor, Long directionId) {
        switch (actor.role()) {
            case ROLE_ADMIN -> {
                // 管理员可不带 directionId（学院级）或任选方向。
            }
            case ROLE_LEADER -> {
                if (directionId == null) {
                    throw ApiException.bad("directionId: 负责人发布方向级公告时必须携带所辖方向");
                }
                if (!actor.managedDirectionIds().contains(directionId)) {
                    throw ApiException.forbidden();
                }
            }
            default -> throw ApiException.forbidden();
        }
    }

    private void requireWithdrawRole(SessionPrincipal actor, Announcement announcement) {
        if (ROLE_ADMIN.equals(actor.role())) return;
        if (!ROLE_LEADER.equals(actor.role())) throw ApiException.forbidden();
        if (announcement.getDirectionId() != null
                && !actor.managedDirectionIds().contains(announcement.getDirectionId())) {
            // 不可见的方向公告按不存在处理，避免枚举。
            throw ApiException.notFound();
        }
        if (announcement.getCreatedBy() != actor.userId()) {
            // 可见但非本人发布（含学院级）：无权撤回。
            throw ApiException.forbidden();
        }
    }

    private void requireDirectionExists(Long directionId) {
        if (directionId == null) return;
        if (directionMapper.selectById(directionId) == null) throw ApiException.notFound();
    }
}
