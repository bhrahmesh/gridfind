package com.grydfynd.calendar.realtime;

import com.grydfynd.security.websocket.WebSocketSessionRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listens for committed calendar & membership domain events AFTER_COMMIT
 * so rolled-back or failed mutations never notify subscribers.
 */
@Component
public class CalendarEventListener {

    private final CalendarNotificationPublisher publisher;
    private final WebSocketSessionRegistry sessionRegistry;

    public CalendarEventListener(
            CalendarNotificationPublisher publisher,
            WebSocketSessionRegistry sessionRegistry) {
        this.publisher = publisher;
        this.sessionRegistry = sessionRegistry;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCalendarChanged(CalendarChangedEvent event) {
        publisher.publish(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMembershipRevoked(TenantMembershipRevokedEvent event) {
        sessionRegistry.closeSessionsForTenantUser(
                event.tenantId(), event.userId(), "Membership revoked");
    }
}
