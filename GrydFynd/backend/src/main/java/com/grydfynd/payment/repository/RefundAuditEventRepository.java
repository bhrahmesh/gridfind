package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.RefundAuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RefundAuditEventRepository extends JpaRepository<RefundAuditEvent, UUID> {
    List<RefundAuditEvent> findAllByRefundIdOrderByCreatedAtAsc(UUID refundId);
}
