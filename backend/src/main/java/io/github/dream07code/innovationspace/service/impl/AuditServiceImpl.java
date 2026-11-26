package io.github.dream07code.innovationspace.service.impl;

import io.github.dream07code.innovationspace.entity.AuditLog;
import io.github.dream07code.innovationspace.mapper.AuditLogMapper;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AuditService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;

@Service
public class AuditServiceImpl implements AuditService {

    private final AuditLogMapper auditLogMapper;
    private final Clock clock;

    public AuditServiceImpl(AuditLogMapper auditLogMapper, Clock clock) {
        this.auditLogMapper = auditLogMapper;
        this.clock = clock;
    }

    @Override
    public void record(SessionPrincipal actor, String action, String resourceType, Long resourceId, String summary) {
        AuditLog log = new AuditLog();
        log.setActorUserId(actor.userId());
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setSummary(summary);
        log.setResult("SUCCESS");
        log.setOccurredAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        auditLogMapper.insert(log);
    }
}
