package com.grydfynd.financial.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.ledger.entity.FinancialAuditEvent;
import com.grydfynd.financial.ledger.repository.FinancialAuditEventRepository;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class FinancialAuditService {

    private final FinancialAuditEventRepository auditRepository;
    private final ObjectMapper objectMapper;

    public FinancialAuditService(
            FinancialAuditEventRepository auditRepository,
            ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
        this.objectMapper = objectMapper;
    }

    public void record(
            Tenant tenant,
            String entityType,
            UUID entityId,
            String eventType,
            User actorUser,
            ActorType actorType,
            Long amountPaise,
            String currency,
            Map<String, Object> details,
            String correlationId) {

        FinancialAuditEvent event = new FinancialAuditEvent();
        event.setTenant(tenant);
        event.setEntityType(entityType);
        event.setEntityId(entityId);
        event.setEventType(eventType);
        event.setActorUser(actorUser);
        event.setActorType(actorType != null ? actorType : ActorType.SYSTEM);
        event.setAmountPaise(amountPaise);
        event.setCurrency(currency);
        event.setCorrelationId(correlationId);
        if (details != null && !details.isEmpty()) {
            try {
                event.setDetailsJson(objectMapper.writeValueAsString(details));
            } catch (Exception ex) {
                event.setDetailsJson("{\"error\":\"serialization_failed\"}");
            }
        }
        auditRepository.save(event);
    }
}
