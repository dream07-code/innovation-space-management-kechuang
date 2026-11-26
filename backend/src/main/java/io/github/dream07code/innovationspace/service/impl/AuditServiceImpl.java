package io.github.dream07code.innovationspace.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.util.Jsons;
import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.entity.AuditLog;
import io.github.dream07code.innovationspace.mapper.AuditLogMapper;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AuditService;
import io.github.dream07code.innovationspace.service.support.MemberScopePolicy;
import io.github.dream07code.innovationspace.vo.AuditLogVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class AuditServiceImpl implements AuditService {

    private final AuditLogMapper auditLogs;
    private final Clock clock;

    public AuditServiceImpl(AuditLogMapper auditLogs, Clock clock) {
        this.auditLogs = auditLogs;
        this.clock = clock;
    }

    @Override
    public void record(SessionPrincipal actor, String action, String resourceType, Long resourceId, String summary) {
        record(actor.userId(), action, resourceType, resourceId, summary);
    }

    @Override
    public void record(Long actorUserId, String action, String resourceType, Long resourceId, String summary) {
        AuditLog log = new AuditLog();
        log.setActorUserId(actorUserId);
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setSummary(summary);
        log.setResult("SUCCESS");
        log.setOccurredAt(nowUtc());
        auditLogs.insert(log);
    }

    @Override
    public void recordWithDetail(
            SessionPrincipal actor,
            String action,
            String resourceType,
            Long resourceId,
            String reason,
            String summary,
            Map<String, Object> detail) {
        AuditLog log = new AuditLog();
        log.setActorUserId(actor.userId());
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setReason(reason);
        log.setSummary(summary);
        log.setResult("SUCCESS");
        log.setOccurredAt(nowUtc());
        if (detail != null && !detail.isEmpty()) {
            log.setDetail(Jsons.toJson(detail));
        }
        auditLogs.insert(log);
    }

    @Override
    public PageResult<AuditLogVO> page(SessionPrincipal actor, int page, int size, Long resourceId, String action) {
        MemberScopePolicy.admin(actor);
        if (page < 1 || size < 1 || size > 200) {
            throw ApiException.bad("page/size: 分页参数必须是 1 到 200");
        }
        var query = Wrappers.<AuditLog>lambdaQuery()
                .eq(resourceId != null, AuditLog::getResourceId, resourceId)
                .eq(action != null, AuditLog::getAction, action)
                .orderByDesc(AuditLog::getOccurredAt)
                .orderByDesc(AuditLog::getId);
        Page<AuditLog> result = auditLogs.selectPage(Page.of(page, size), query);
        var items = result.getRecords().stream().map(this::toVO).toList();
        return PageResult.of(items, page, size, result.getTotal());
    }

    private AuditLogVO toVO(AuditLog log) {
        return new AuditLogVO(
                String.valueOf(log.getId()),
                log.getActorUserId() == null ? null : String.valueOf(log.getActorUserId()),
                log.getAction(),
                log.getResourceType(),
                log.getResourceId() == null ? null : String.valueOf(log.getResourceId()),
                log.getReason(),
                log.getSummary(),
                TimeFormat.toOffset(log.getOccurredAt()));
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
