package com.relaypay.service;

import com.relaypay.domain.AuditLog;
import com.relaypay.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class AuditService {
    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    public void log(String entityType, String entityId, String action, String actor, String details, String correlationId) {
        repo.save(new AuditLog(UUID.randomUUID(), entityType, entityId, action, actor, details, correlationId));
    }
}
